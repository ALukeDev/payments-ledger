package io.github.alukedev.ledger.registration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
public class RegistrationMailer {

    private static final Logger log = LoggerFactory.getLogger(RegistrationMailer.class);

    private final JavaMailSender mailSender;
    private final RegistrationProperties properties;

    public RegistrationMailer(JavaMailSender mailSender, RegistrationProperties properties) {
        this.mailSender = mailSender;
        this.properties = properties;
    }

    @Async
    public void sendLink(String email, RegistrationToken token) {
        send(email, "Finish creating your account", """
                Use this link to finish creating your account:

                %s#token=%s

                It expires in %d minutes. If you did not ask for it, you can ignore this email.
                """.formatted(
                properties.completionPage(), token.value(), properties.linkLifetime().toMinutes()));
    }

    @Async
    public void sendAlreadyRegistered(String email) {
        send(email, "You already have an account", """
                Someone asked to create an account with this email address, but you already have one.

                If it was you, log in instead. If not, you can ignore this email.
                """);
    }

    private void send(String email, String subject, String text) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(properties.mailFrom());
        message.setTo(email);
        message.setSubject(subject);
        message.setText(text);
        try {
            mailSender.send(message);
        } catch (MailException e) {
            // The exception message can contain the recipient's address.
            log.error("Registration email failed: {}", e.getClass().getSimpleName());
        }
    }
}
