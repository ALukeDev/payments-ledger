package io.github.alukedev.ledger.outbox;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class OutboxAge {

    private final OutboxRepository events;
    private final AtomicLong oldestSeconds = new AtomicLong();

    OutboxAge(OutboxRepository events, MeterRegistry meters) {
        this.events = events;
        Gauge.builder("ledger.outbox.oldest.unpublished.age", oldestSeconds, AtomicLong::get)
                .description("How long the oldest unpublished event has been waiting")
                .baseUnit("seconds")
                .register(meters);
    }

    @Scheduled(fixedRate = 10, timeUnit = TimeUnit.SECONDS)
    void measure() {
        Instant now = Instant.now();
        oldestSeconds.set(events.oldestUnpublished()
                .map(created -> Duration.between(created, now).toSeconds())
                .orElse(0L));
    }
}
