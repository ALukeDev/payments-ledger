package io.github.alukedev.ledger.passwordreset;

import io.github.alukedev.ledger.email.Email;
import io.github.alukedev.ledger.email.Mailer;
import io.github.alukedev.ledger.login.LoginAttemptLimiter;
import io.github.alukedev.ledger.login.SignOut;
import io.github.alukedev.ledger.password.BreachedPasswordException;
import io.github.alukedev.ledger.password.PasswordPolicy;
import io.github.alukedev.ledger.security.ClientDetails;
import io.github.alukedev.ledger.security.RateLimiter;
import io.github.alukedev.ledger.security.SecretToken;
import io.github.alukedev.ledger.security.SecurityEventRepository;
import io.github.alukedev.ledger.security.SecurityEventType;
import io.github.alukedev.ledger.security.TooManyAttemptsException;
import io.github.alukedev.ledger.user.EmailAddress;
import io.github.alukedev.ledger.user.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

@Service
class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

    private final PasswordResetLinkRepository links;
    private final UserRepository users;
    private final SignOut signOut;
    private final SecurityEventRepository events;
    private final LoginAttemptLimiter loginLimiter;
    private final RateLimiter requestLimiter;
    private final Mailer mailer;
    private final PasswordPolicy passwords;
    private final TransactionOperations transactions;
    private final PasswordResetProperties properties;
    private final MeterRegistry meters;

    PasswordResetService(
            PasswordResetLinkRepository links,
            UserRepository users,
            SignOut signOut,
            SecurityEventRepository events,
            LoginAttemptLimiter loginLimiter,
            RateLimiter requestLimiter,
            Mailer mailer,
            PasswordPolicy passwords,
            TransactionOperations transactions,
            PasswordResetProperties properties,
            MeterRegistry meters) {
        this.links = links;
        this.users = users;
        this.signOut = signOut;
        this.events = events;
        this.loginLimiter = loginLimiter;
        this.requestLimiter = requestLimiter;
        this.mailer = mailer;
        this.passwords = passwords;
        this.transactions = transactions;
        this.properties = properties;
        this.meters = meters;
    }

    void start(String requestedEmail, String ipAddress) {
        try {
            requestLimiter.check("reset-ip:" + ipAddress, properties.requestsPerIpAddress(),
                    properties.requestWindow(), Instant.now());
        } catch (TooManyAttemptsException e) {
            count("too_many_attempts");
            throw e;
        }
        count("requested");
        String email = EmailAddress.normalise(requestedEmail);
        SecretToken token = SecretToken.generate();
        boolean saved = links.saveUnlessRecentlySent(
                email, token, Instant.now(), properties.linkLifetime(), properties.resendCooldown());
        if (saved && users.findPassword(email).isPresent()) {
            mailer.send(new Email.PasswordResetLink(email, properties.page(), token, properties.linkLifetime()));
        }
    }

    void complete(SecretToken token, String password, ClientDetails client) {
        try {
            ResetUser reset = reset(token, password, client);
            count("completed");
            log.atInfo().addKeyValue("user_id", reset.userId()).log("Password reset");
            mailer.send(new Email.PasswordChanged(reset.email()));
        } catch (InvalidPasswordResetLinkException e) {
            count("link_invalid");
            throw e;
        } catch (BreachedPasswordException e) {
            count("password_breached");
            throw e;
        }
    }

    private ResetUser reset(SecretToken token, String password, ClientDetails client) {
        if (!links.isUsable(token, Instant.now())) {
            throw new InvalidPasswordResetLinkException();
        }
        String passwordHash = passwords.hashNewPassword(password);

        return transactions.execute(transaction -> {
            Instant now = Instant.now();
            String email = links.consume(token, now).orElseThrow(InvalidPasswordResetLinkException::new);
            UUID userId = users.changePassword(email, passwordHash)
                    .orElseThrow(InvalidPasswordResetLinkException::new);
            signOut.everywhere(userId);
            loginLimiter.clearAccount(email);
            events.record(userId, SecurityEventType.PASSWORD_RESET, client, now);
            return new ResetUser(userId, email);
        });
    }

    private void count(String outcome) {
        meters.counter("ledger.password-resets", "outcome", outcome).increment();
    }

    private record ResetUser(UUID userId, String email) {
    }
}
