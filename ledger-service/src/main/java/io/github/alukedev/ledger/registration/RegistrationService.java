package io.github.alukedev.ledger.registration;

import java.time.Instant;
import java.util.Locale;
import org.springframework.stereotype.Service;

@Service
class RegistrationService {

    private final RegistrationLinkRepository links;
    private final RegistrationMailer mailer;
    private final RegistrationProperties properties;

    RegistrationService(
            RegistrationLinkRepository links, RegistrationMailer mailer, RegistrationProperties properties) {
        this.links = links;
        this.mailer = mailer;
        this.properties = properties;
    }

    void start(String requestedEmail) {
        String email = requestedEmail.toLowerCase(Locale.ROOT);
        RegistrationToken token = RegistrationToken.generate();
        boolean saved = links.saveUnlessRecentlySent(
                email, token, Instant.now(), properties.linkLifetime(), properties.resendCooldown());
        if (saved) {
            mailer.sendLink(email, token);
        }
    }
}
