package io.github.alukedev.notifications;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("notifications")
record NotificationsProperties(
        String transfersTopic, Duration retention, Retry retry, Ledger ledger, Email email) {

    record Retry(Duration firstDelay, Duration longestDelay, int retries) {
    }

    record Ledger(URI url, String token, Duration timeout) {
    }

    record Email(
            String from,
            Duration interval,
            int batchSize,
            Duration firstRetry,
            Duration longestRetry,
            Duration giveUpAfter) {
    }
}
