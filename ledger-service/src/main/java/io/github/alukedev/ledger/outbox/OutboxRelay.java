package io.github.alukedev.ledger.outbox;

import static java.nio.charset.StandardCharsets.UTF_8;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.errors.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

@Component
class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository events;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionOperations transactions;
    private final OutboxProperties properties;
    private final MeterRegistry meters;

    OutboxRelay(
            OutboxRepository events,
            KafkaTemplate<String, String> kafka,
            TransactionOperations transactions,
            OutboxProperties properties,
            MeterRegistry meters) {
        this.events = events;
        this.kafka = kafka;
        this.transactions = transactions;
        this.properties = properties;
        this.meters = meters;
    }

    @Scheduled(fixedRateString = "${ledger.outbox.relay-interval}",
            initialDelayString = "${ledger.outbox.relay-interval}")
    void run() {
        int published;
        do {
            published = transactions.execute(transaction -> events.lockForPublishing() ? publishBatch() : 0);
        } while (published == properties.batchSize());
    }

    private int publishBatch() {
        Map<UUID, CompletableFuture<?>> sends = new LinkedHashMap<>();
        List<Throwable> failures = new ArrayList<>();
        for (StoredEvent event : firstOfEachKey(events.findUnpublished(properties.batchSize()))) {
            try {
                sends.put(event.id(), kafka.send(message(event)));
            } catch (KafkaException e) {
                failures.add(e.getCause());
                if (e.getCause() instanceof TimeoutException) {
                    break;
                }
            }
        }

        List<UUID> published = new ArrayList<>();
        sends.forEach((id, send) -> {
            try {
                send.join();
                published.add(id);
            } catch (CompletionException e) {
                failures.add(e.getCause());
            }
        });

        if (!published.isEmpty()) {
            events.markPublished(published, Instant.now());
        }
        count("published", published.size());
        count("failed", failures.size());
        if (!failures.isEmpty()) {
            log.atWarn().setCause(failures.getFirst()).log("{} events could not be published", failures.size());
        }
        return published.size();
    }

    private static List<StoredEvent> firstOfEachKey(List<StoredEvent> batch) {
        Set<UUID> keys = new HashSet<>();
        return batch.stream().filter(event -> keys.add(event.messageKey())).toList();
    }

    private ProducerRecord<String, String> message(StoredEvent event) {
        var message = new ProducerRecord<>(properties.topic(), event.messageKey().toString(), event.payload());
        message.headers().add("event_id", event.id().toString().getBytes(UTF_8));
        message.headers().add("event_type", event.eventType().getBytes(UTF_8));
        if (event.traceParent() != null) {
            message.headers().add("traceparent", event.traceParent().getBytes(UTF_8));
        }
        return message;
    }

    private void count(String outcome, int events) {
        meters.counter("ledger.outbox.events", "outcome", outcome).increment(events);
    }
}
