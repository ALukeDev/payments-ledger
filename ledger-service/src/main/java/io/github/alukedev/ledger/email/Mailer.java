package io.github.alukedev.ledger.email;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
public class Mailer {

    private static final Logger log = LoggerFactory.getLogger(Mailer.class);

    private final JavaMailSender mailSender;
    private final MailProperties properties;
    private final MeterRegistry meters;

    Mailer(JavaMailSender mailSender, MailProperties properties, MeterRegistry meters) {
        this.mailSender = mailSender;
        this.properties = properties;
        this.meters = meters;
    }

    @Async
    public void send(Email email) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(properties.from());
        message.setTo(email.to());
        message.setSubject(email.subject());
        message.setText(email.body());
        String type = type(email);
        try {
            mailSender.send(message);
            count(type, "sent");
        } catch (MailException e) {
            count(type, "failed");
            // The exception message can contain the recipient's address.
            log.atError().addKeyValue("type", type).log("Email failed: {}", e.getClass().getSimpleName());
        }
    }

    private static String type(Email email) {
        return switch (email) {
            case Email.SignUpLink link -> "sign_up_link";
            case Email.AlreadyRegistered notice -> "already_registered";
            case Email.PasswordResetLink link -> "reset_link";
            case Email.PasswordChanged notice -> "password_changed";
        };
    }

    private void count(String type, String outcome) {
        meters.counter("ledger.emails", "type", type, "outcome", outcome).increment();
    }
}
