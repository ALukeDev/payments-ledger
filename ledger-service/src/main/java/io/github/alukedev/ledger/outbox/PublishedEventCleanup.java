package io.github.alukedev.ledger.outbox;

import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class PublishedEventCleanup {

    private final OutboxRepository events;
    private final OutboxProperties properties;

    PublishedEventCleanup(OutboxRepository events, OutboxProperties properties) {
        this.events = events;
        this.properties = properties;
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)
    void deletePublished() {
        events.deletePublishedBefore(properties.retention(), Instant.now());
    }
}
