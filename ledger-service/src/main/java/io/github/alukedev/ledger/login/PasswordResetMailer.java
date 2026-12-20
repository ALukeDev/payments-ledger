package io.github.alukedev.ledger.login;

import io.github.alukedev.ledger.registration.RegistrationProperties;
import io.github.alukedev.ledger.security.SecretToken;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
class PasswordResetMailer {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetMailer.class);

    private final JavaMailSender mailSender;
    private final PasswordResetProperties properties;
    private final String mailFrom;
    private final MeterRegistry meters;

    PasswordResetMailer(
            JavaMailSender mailSender,
            PasswordResetProperties properties,
            RegistrationProperties registration,
            MeterRegistry meters) {
        this.mailSender = mailSender;
        this.properties = properties;
        this.mailFrom = registration.mailFrom();
        this.meters = meters;
    }

    @Async
    public void sendLink(String email, SecretToken token) {
        send("reset_link", email, "Reset your password", """
                Use this link to choose a new password:

                %s#token=%s

                It expires in %d minutes and works once. If you did not ask for it, you can ignore this email \
                and your password will stay the same.
                """.formatted(properties.page(), token.value(), properties.linkLifetime().toMinutes()));
    }

    @Async
    public void sendPasswordChanged(String email) {
        send("password_changed", email, "Your password was changed", """
                Your password was just changed, and every device has been logged out.

                If this was not you, reset your password straight away.
                """);
    }

    private void send(String type, String email, String subject, String text) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(mailFrom);
        message.setTo(email);
        message.setSubject(subject);
        message.setText(text);
        try {
            mailSender.send(message);
            meters.counter("ledger.password-reset.emails", "type", type, "outcome", "sent").increment();
        } catch (MailException e) {
            meters.counter("ledger.password-reset.emails", "type", type, "outcome", "failed").increment();
            // The exception message can contain the recipient's address.
            log.error("Password reset email failed: {}", e.getClass().getSimpleName());
        }
    }
}
