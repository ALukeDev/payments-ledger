package io.github.alukedev.notifications;

import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class OldNotificationCleanup {

    private final NotificationRepository notifications;
    private final NotificationsProperties properties;

    OldNotificationCleanup(NotificationRepository notifications, NotificationsProperties properties) {
        this.notifications = notifications;
        this.properties = properties;
    }

    @Scheduled(fixedRate = 1, timeUnit = TimeUnit.HOURS)
    void deleteOld() {
        notifications.deleteFinishedBefore(Instant.now().minus(properties.retention()));
    }
}
