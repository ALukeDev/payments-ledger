package io.github.alukedev.notifications;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class EmailSender {

    private static final Logger log = LoggerFactory.getLogger(EmailSender.class);

    private final NotificationQueue queue;
    private final ContactClient contacts;
    private final JavaMailSender mail;
    private final NotificationsProperties.Email settings;
    private final MeterRegistry meters;

    EmailSender(
            NotificationQueue queue,
            ContactClient contacts,
            JavaMailSender mail,
            NotificationsProperties properties,
            MeterRegistry meters) {
        this.queue = queue;
        this.contacts = contacts;
        this.mail = mail;
        this.settings = properties.email();
        this.meters = meters;
    }

    @Scheduled(fixedDelayString = "${notifications.email.interval}",
            initialDelayString = "${notifications.email.interval}")
    void run() {
        List<Notification> due;
        do {
            due = queue.claimDue(Instant.now());
            try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                due.forEach(notification -> executor.submit(() -> send(notification)));
            }
        } while (due.size() == settings.batchSize());
    }

    private void send(Notification notification) {
        try {
            Optional<String> email = contacts.emailOf(notification.accountId());
            if (email.isEmpty()) {
                giveUp(notification, "the account has no owner");
                return;
            }
            mail.send(PaymentReceivedEmail.to(email.get(), settings.from(), notification));
            queue.markSent(notification.id(), Instant.now());
            count("sent");
        } catch (RuntimeException e) {
            count("failed");
            if (notification.createdAt().plus(settings.giveUpAfter()).isBefore(Instant.now())) {
                giveUp(notification, e.getClass().getSimpleName());
                return;
            }
            // The exception message can contain the recipient's address.
            log.atWarn()
                    .addKeyValue("notification_id", notification.id())
                    .log("Email failed and will be tried again: {}", e.getClass().getSimpleName());
        }
    }

    private void giveUp(Notification notification, String reason) {
        queue.giveUp(notification.id());
        count("gave_up");
        log.atError().addKeyValue("notification_id", notification.id()).log("Email will not be sent: {}", reason);
    }

    private void count(String outcome) {
        meters.counter("notifications.emails", "outcome", outcome).increment();
    }
}
