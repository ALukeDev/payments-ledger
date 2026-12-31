package io.github.alukedev.notifications;

import static java.nio.charset.StandardCharsets.UTF_8;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.jspecify.annotations.Nullable;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
class TransferListener {

    private static final String TRANSFER_COMPLETED = "transfer.completed";
    private static final String PAYMENT = "payment";

    private final NotificationRepository notifications;
    private final JsonMapper json;
    private final MeterRegistry meters;

    TransferListener(NotificationRepository notifications, JsonMapper json, MeterRegistry meters) {
        this.notifications = notifications;
        this.json = json;
        this.meters = meters;
    }

    @KafkaListener(topics = "${notifications.transfers-topic}")
    void receive(ConsumerRecord<String, String> message) {
        if (!header(message, "event_type").equals(TRANSFER_COMPLETED)) {
            count("ignored");
            return;
        }
        UUID eventId = UUID.fromString(header(message, "event_id"));
        TransferCompleted transfer = json.readValue(message.value(), TransferCompleted.class);
        if (!transfer.transferType().equals(PAYMENT)) {
            count("ignored");
            return;
        }
        if (notifications.existsByEventId(eventId)) {
            count("duplicate");
            return;
        }
        notifications.save(new Notification(eventId, transfer, traceParent(message), Instant.now()));
        count("created");
    }

    private static @Nullable String traceParent(ConsumerRecord<String, String> message) {
        Header header = message.headers().lastHeader("traceparent");
        return header == null ? null : new String(header.value(), UTF_8);
    }

    private static String header(ConsumerRecord<String, String> message, String name) {
        Header header = message.headers().lastHeader(name);
        if (header == null) {
            throw new IllegalArgumentException("Missing header: " + name);
        }
        return new String(header.value(), UTF_8);
    }

    private void count(String outcome) {
        meters.counter("notifications.events", "outcome", outcome).increment();
    }
}
