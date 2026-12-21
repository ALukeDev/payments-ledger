package io.github.alukedev.ledger.registration;

import io.github.alukedev.ledger.email.Email;
import io.github.alukedev.ledger.email.Mailer;
import io.github.alukedev.ledger.password.BreachedPasswordException;
import io.github.alukedev.ledger.password.PasswordPolicy;
import io.github.alukedev.ledger.security.RateLimiter;
import io.github.alukedev.ledger.security.SecretToken;
import io.github.alukedev.ledger.security.TooManyAttemptsException;
import io.github.alukedev.ledger.user.EmailAddress;
import io.github.alukedev.ledger.user.UserRepository;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

@Service
class RegistrationService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationService.class);

    private final RegistrationLinkRepository links;
    private final UserRepository users;
    private final Mailer mailer;
    private final PasswordPolicy passwords;
    private final RateLimiter limiter;
    private final TransactionOperations transactions;
    private final RegistrationProperties properties;
    private final RegistrationMetrics metrics;

    RegistrationService(
            RegistrationLinkRepository links,
            UserRepository users,
            Mailer mailer,
            PasswordPolicy passwords,
            RateLimiter limiter,
            TransactionOperations transactions,
            RegistrationProperties properties,
            RegistrationMetrics metrics) {
        this.links = links;
        this.users = users;
        this.mailer = mailer;
        this.passwords = passwords;
        this.limiter = limiter;
        this.transactions = transactions;
        this.properties = properties;
        this.metrics = metrics;
    }

    void start(String requestedEmail, String ipAddress) {
        try {
            limiter.check("registration-ip:" + ipAddress, properties.requestsPerIpAddress(),
                    properties.requestWindow(), Instant.now());
        } catch (TooManyAttemptsException e) {
            metrics.request("too_many_attempts");
            throw e;
        }
        metrics.request("accepted");
        String email = EmailAddress.normalise(requestedEmail);
        SecretToken token = SecretToken.generate();
        boolean saved = links.saveUnlessRecentlySent(
                email, token, Instant.now(), properties.linkLifetime(), properties.resendCooldown());
        if (!saved) {
            return;
        }
        if (users.existsByEmail(email)) {
            mailer.send(new Email.AlreadyRegistered(email));
        } else {
            mailer.send(new Email.SignUpLink(email, properties.completionPage(), token, properties.linkLifetime()));
        }
    }

    void complete(SecretToken token, String name, String password) {
        try {
            UUID userId = createUser(token, name, password);
            metrics.completion("created");
            log.atInfo().addKeyValue("user_id", userId).log("User registered");
        } catch (InvalidRegistrationLinkException e) {
            metrics.completion("link_invalid");
            throw e;
        } catch (BreachedPasswordException e) {
            metrics.completion("password_breached");
            throw e;
        }
    }

    private UUID createUser(SecretToken token, String name, String password) {
        if (!links.isUsable(token, Instant.now())) {
            throw new InvalidRegistrationLinkException();
        }
        String passwordHash = passwords.hashNewPassword(password);

        return transactions.execute(transaction -> {
            Instant now = Instant.now();
            String email = links.consume(token, now).orElseThrow(InvalidRegistrationLinkException::new);
            return users.createUnlessRegistered(email, name, passwordHash, now)
                    .orElseThrow(InvalidRegistrationLinkException::new);
        });
    }
}
