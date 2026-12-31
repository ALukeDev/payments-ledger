package io.github.alukedev.notifications;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("notifications")
record NotificationsProperties(String transfersTopic, Retry retry) {

    record Retry(Duration firstDelay, Duration longestDelay, int retries) {
    }
}
