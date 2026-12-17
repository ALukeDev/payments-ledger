package io.github.alukedev.ledger.registration;

import io.github.alukedev.ledger.user.UserRepository;
import java.time.Instant;
import java.util.Locale;
import org.springframework.security.authentication.password.CompromisedPasswordChecker;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

@Service
class RegistrationService {

    private final RegistrationLinkRepository links;
    private final UserRepository users;
    private final RegistrationMailer mailer;
    private final CompromisedPasswordChecker breachedPasswords;
    private final PasswordEncoder passwordEncoder;
    private final TransactionOperations transactions;
    private final RegistrationProperties properties;

    RegistrationService(
            RegistrationLinkRepository links,
            UserRepository users,
            RegistrationMailer mailer,
            CompromisedPasswordChecker breachedPasswords,
            PasswordEncoder passwordEncoder,
            TransactionOperations transactions,
            RegistrationProperties properties) {
        this.links = links;
        this.users = users;
        this.mailer = mailer;
        this.breachedPasswords = breachedPasswords;
        this.passwordEncoder = passwordEncoder;
        this.transactions = transactions;
        this.properties = properties;
    }

    void start(String requestedEmail) {
        String email = requestedEmail.toLowerCase(Locale.ROOT);
        RegistrationToken token = RegistrationToken.generate();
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

    void complete(RegistrationToken token, String name, String password) {
        if (!links.isUsable(token, Instant.now())) {
            throw new InvalidRegistrationLinkException();
        }
        if (breachedPasswords.check(password).isCompromised()) {
            throw new BreachedPasswordException();
        }
        String passwordHash = passwordEncoder.encode(password);

        transactions.executeWithoutResult(transaction -> {
            Instant now = Instant.now();
            String email = links.consume(token, now).orElseThrow(InvalidRegistrationLinkException::new);
            if (!users.createUnlessRegistered(email, name, passwordHash, now)) {
                throw new InvalidRegistrationLinkException();
            }
        });
    }
}
