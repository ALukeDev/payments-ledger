package io.github.alukedev.ledger.registration;

import io.github.alukedev.ledger.security.SecretToken;
import io.github.alukedev.ledger.user.EmailAddress;
import io.github.alukedev.ledger.user.UserRepository;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.password.CompromisedPasswordChecker;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

@Service
class RegistrationService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationService.class);

    private final RegistrationLinkRepository links;
    private final UserRepository users;
    private final RegistrationMailer mailer;
    private final CompromisedPasswordChecker breachedPasswords;
    private final PasswordEncoder passwordEncoder;
    private final TransactionOperations transactions;
    private final RegistrationProperties properties;
    private final RegistrationMetrics metrics;
    private final ObservationRegistry observations;

    RegistrationService(
            RegistrationLinkRepository links,
            UserRepository users,
            RegistrationMailer mailer,
            CompromisedPasswordChecker breachedPasswords,
            PasswordEncoder passwordEncoder,
            TransactionOperations transactions,
            RegistrationProperties properties,
            RegistrationMetrics metrics,
            ObservationRegistry observations) {
        this.links = links;
        this.users = users;
        this.mailer = mailer;
        this.breachedPasswords = breachedPasswords;
        this.passwordEncoder = passwordEncoder;
        this.transactions = transactions;
        this.properties = properties;
        this.metrics = metrics;
        this.observations = observations;
    }

    void start(String requestedEmail) {
        String email = EmailAddress.normalise(requestedEmail);
        SecretToken token = SecretToken.generate();
        boolean saved = links.saveUnlessRecentlySent(
                email, token, Instant.now(), properties.linkLifetime(), properties.resendCooldown());
        if (!saved) {
            return;
        }
        if (users.existsByEmail(email)) {
            mailer.sendAlreadyRegistered(email);
        } else {
            mailer.sendLink(email, token);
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
        boolean breached = Observation.createNotStarted("ledger.password.breach-check", observations)
                .observe(() -> breachedPasswords.check(password).isCompromised());
        if (breached) {
            throw new BreachedPasswordException();
        }
        String passwordHash = Observation.createNotStarted("ledger.password.hash", observations)
                .observe(() -> passwordEncoder.encode(password));

        return transactions.execute(transaction -> {
            Instant now = Instant.now();
            String email = links.consume(token, now).orElseThrow(InvalidRegistrationLinkException::new);
            return users.createUnlessRegistered(email, name, passwordHash, now)
                    .orElseThrow(InvalidRegistrationLinkException::new);
        });
    }
}
