package io.github.alukedev.ledger.login;

import io.github.alukedev.ledger.security.CurrentSession;
import io.github.alukedev.ledger.security.SecretToken;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

@Service
class LoginService {

    private static final Logger log = LoggerFactory.getLogger(LoginService.class);

    private final UserRepository users;
    private final SessionRepository sessions;
    private final SecurityEventRepository events;
    private final LoginAttemptLimiter limiter;
    private final PasswordEncoder passwordEncoder;
    private final TransactionOperations transactions;
    private final MeterRegistry meters;
    private final ObservationRegistry observations;
    private final String unmatchableHash;

    LoginService(
            UserRepository users,
            SessionRepository sessions,
            SecurityEventRepository events,
            LoginAttemptLimiter limiter,
            PasswordEncoder passwordEncoder,
            TransactionOperations transactions,
            MeterRegistry meters,
            ObservationRegistry observations) {
        this.users = users;
        this.sessions = sessions;
        this.events = events;
        this.limiter = limiter;
        this.passwordEncoder = passwordEncoder;
        this.transactions = transactions;
        this.meters = meters;
        this.observations = observations;
        this.unmatchableHash = passwordEncoder.encode(SecretToken.generate().value());
    }

    SecretToken logIn(String requestedEmail, String password, ClientDetails client) {
        String email = EmailAddress.normalise(requestedEmail);
        try {
            limiter.recordAttempt(email, client.ipAddress(), Instant.now());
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

        SecretToken token = SecretToken.generate();
        transactions.executeWithoutResult(transaction -> {
            Instant now = Instant.now();
            sessions.create(token, userId, now);
            events.record(userId, SecurityEventType.LOGIN_SUCCEEDED, client, now);
            limiter.clearAccount(email);
        });
        count("succeeded");
        log.atInfo().addKeyValue("user_id", userId).log("Login succeeded");
        return token;
    }

    void logOut(CurrentSession session, ClientDetails client) {
        transactions.executeWithoutResult(transaction -> {
            sessions.delete(session.token());
            events.record(session.userId(), SecurityEventType.LOGGED_OUT, client, Instant.now());
        });
    }

    void logOutEverywhere(CurrentSession session, ClientDetails client) {
        transactions.executeWithoutResult(transaction -> {
            sessions.deleteAll(session.userId());
            events.record(session.userId(), SecurityEventType.LOGGED_OUT_EVERYWHERE, client, Instant.now());
        });
        log.atInfo().addKeyValue("user_id", session.userId()).log("Logged out everywhere");
    }

    private boolean matches(String password, String hash) {
        return Observation.createNotStarted("ledger.password.verify", observations)
                .observe(() -> passwordEncoder.matches(password, hash));
    }

    private void count(String outcome) {
        meters.counter("ledger.logins", "outcome", outcome).increment();
    }
}
