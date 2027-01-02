package io.github.alukedev.ledger.login;

import io.github.alukedev.ledger.security.ClientDetails;
import io.github.alukedev.ledger.security.CurrentSession;
import io.github.alukedev.ledger.security.SecretToken;
import io.github.alukedev.ledger.security.SecurityEventRepository;
import io.github.alukedev.ledger.security.SecurityEventType;
import io.github.alukedev.ledger.security.TooManyAttemptsException;
import io.github.alukedev.ledger.user.EmailAddress;
import io.github.alukedev.ledger.user.StoredPassword;
import io.github.alukedev.ledger.user.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.ErrorResponseException;

@Service
class LoginService {

    private static final Logger log = LoggerFactory.getLogger(LoginService.class);

    private final UserRepository users;
    private final SessionRepository sessions;
    private final TrustedDeviceRepository devices;
    private final SecurityEventRepository events;
    private final LoginAttemptLimiter limiter;
    private final SignOut signOut;
    private final PasswordEncoder passwordEncoder;
    private final TransactionOperations transactions;
    private final MeterRegistry meters;
    private final ObservationRegistry observations;
    private final String unmatchableHash;

    LoginService(
            UserRepository users,
            SessionRepository sessions,
            TrustedDeviceRepository devices,
            SecurityEventRepository events,
            LoginAttemptLimiter limiter,
            SignOut signOut,
            PasswordEncoder passwordEncoder,
            TransactionOperations transactions,
            MeterRegistry meters,
            ObservationRegistry observations) {
        this.users = users;
        this.sessions = sessions;
        this.devices = devices;
        this.events = events;
        this.limiter = limiter;
        this.signOut = signOut;
        this.passwordEncoder = passwordEncoder;
        this.transactions = transactions;
        this.meters = meters;
        this.observations = observations;
        this.unmatchableHash = passwordEncoder.encode(SecretToken.generate().value());
    }

    LoginResult logIn(
            String requestedEmail, String password, Optional<SecretToken> device, ClientDetails client) {
        String email = EmailAddress.normalise(requestedEmail);
        Optional<SecretToken> trustedDevice =
                device.filter(token -> devices.isTrustedFor(token, email, Instant.now()));
        try {
            recordAttempt(email, trustedDevice, client);
        } catch (TooManyAttemptsException e) {
            count("too_many_attempts");
            throw e;
        }

        Optional<StoredPassword> stored = users.findPassword(email);
        // Unknown emails do the same work as known ones, so response times do not reveal who has an account.
        boolean matches = matches(password, stored.map(StoredPassword::hash).orElse(unmatchableHash));
        if (stored.isEmpty()) {
            events.record(null, SecurityEventType.LOGIN_FAILED, client, Instant.now());
            count("unknown_email");
            log.info("Login failed: unknown email");
            throw new LoginFailedException();
        }

        UUID userId = stored.get().userId();
        if (!matches) {
            events.record(userId, SecurityEventType.LOGIN_FAILED, client, Instant.now());
            count("wrong_password");
            log.atInfo().addKeyValue("user_id", userId).log("Login failed: wrong password");
            throw new LoginFailedException();
        }

        SecretToken session = SecretToken.generate();
        Optional<SecretToken> newDevice =
                trustedDevice.isPresent() ? Optional.empty() : Optional.of(SecretToken.generate());
        transactions.executeWithoutResult(transaction -> {
            Instant now = Instant.now();
            sessions.create(session, userId, now);
            trustedDevice.ifPresent(token -> {
                devices.recordUse(token, now);
                limiter.clearDevice(token);
            });
            newDevice.ifPresent(token -> devices.create(token, userId, now));
            events.record(userId, SecurityEventType.LOGIN_SUCCEEDED, client, now);
            limiter.clearAccount(email);
        });
        count("succeeded");
        log.atInfo().addKeyValue("user_id", userId).log("Login succeeded");
        return new LoginResult(session, newDevice);
    }

    ReplacedSession reauthenticate(
            CurrentSession session, String password, Optional<SecretToken> device, ClientDetails client) {
        UUID userId = session.userId();
        String email = users.findById(userId).orElseThrow().email();
        Optional<SecretToken> trustedDevice =
                device.filter(token -> devices.isTrustedFor(token, email, Instant.now()));
        recordAttempt(email, trustedDevice, client);

        if (!matches(password, users.findPassword(email).map(StoredPassword::hash).orElse(unmatchableHash))) {
            events.record(userId, SecurityEventType.REAUTHENTICATION_FAILED, client, Instant.now());
            log.atInfo().addKeyValue("user_id", userId).log("Reauthentication failed: wrong password");
            throw new PasswordIncorrectException();
        }

        SecretToken replacement = SecretToken.generate();
        Instant expiresAt = transactions.execute(transaction -> {
            Instant now = Instant.now();
            Instant expiry = sessions.replaceAfterReauthentication(session.token(), replacement, now)
                    .orElseThrow(() -> new ErrorResponseException(HttpStatus.UNAUTHORIZED));
            events.record(userId, SecurityEventType.REAUTHENTICATED, client, now);
            trustedDevice.ifPresentOrElse(limiter::clearDevice, () -> limiter.clearAccount(email));
            return expiry;
        });
        log.atInfo().addKeyValue("user_id", userId).log("Reauthentication succeeded");
        return new ReplacedSession(replacement, expiresAt);
    }

    void logOut(CurrentSession session, ClientDetails client) {
        transactions.executeWithoutResult(transaction -> {
            sessions.delete(session.token());
            events.record(session.userId(), SecurityEventType.LOGGED_OUT, client, Instant.now());
        });
    }

    void logOutEverywhere(CurrentSession session, ClientDetails client) {
        transactions.executeWithoutResult(transaction -> {
            signOut.everywhere(session.userId());
            events.record(session.userId(), SecurityEventType.LOGGED_OUT_EVERYWHERE, client, Instant.now());
        });
        log.atInfo().addKeyValue("user_id", session.userId()).log("Logged out everywhere");
    }

    record LoginResult(SecretToken session, Optional<SecretToken> newDevice) {
    }

    record ReplacedSession(SecretToken token, Instant expiresAt) {
    }

    private void recordAttempt(String email, Optional<SecretToken> trustedDevice, ClientDetails client) {
        if (trustedDevice.isPresent()) {
            limiter.recordTrustedDeviceAttempt(trustedDevice.get(), client.ipAddress(), Instant.now());
        } else {
            limiter.recordAttempt(email, client.ipAddress(), Instant.now());
        }
    }

    private boolean matches(String password, String hash) {
        return Observation.createNotStarted("ledger.password.verify", observations)
                .observe(() -> passwordEncoder.matches(password, hash));
    }

    private void count(String outcome) {
        meters.counter("ledger.logins", "outcome", outcome).increment();
    }
}
