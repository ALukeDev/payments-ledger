package io.github.alukedev.notifications;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class NotificationQueue {

    private final NotificationRepository notifications;
    private final NotificationsProperties.Email settings;

    NotificationQueue(NotificationRepository notifications, NotificationsProperties properties) {
        this.notifications = notifications;
        this.settings = properties.email();
    }

    @Transactional
    public List<Notification> claimDue(Instant now) {
        List<Notification> due = notifications.findByNextAttemptAtLessThanEqualOrderByNextAttemptAt(
                now, Limit.of(settings.batchSize()));
        due.forEach(notification -> notification.startAttempt(now.plus(delayAfter(notification.attempts()))));
        return due;
    }

    @Transactional
    public void markSent(UUID id, Instant now) {
        notifications.findById(id).orElseThrow().markSent(now);
    }

    @Transactional
    public void giveUp(UUID id) {
        notifications.findById(id).orElseThrow().giveUp();
    }

    private Duration delayAfter(int attempts) {
        Duration delay = settings.firstRetry().multipliedBy(1L << Math.min(attempts, 20));
        return delay.compareTo(settings.longestRetry()) < 0 ? delay : settings.longestRetry();
    }
}
