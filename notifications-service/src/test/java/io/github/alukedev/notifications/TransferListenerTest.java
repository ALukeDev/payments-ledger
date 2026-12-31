package io.github.alukedev.notifications;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.CannotCreateTransactionException;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class TransferListenerTest {

    private static final String TOPIC = "ledger.transfers";
    private static final String TRACE_PARENT = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";
    private static final Instant COMPLETED_AT = Instant.parse("2026-12-31T12:00:00Z");

    @Autowired
    private KafkaTemplate<String, String> producer;

    @Autowired
    private NotificationRepository notifications;

    @Autowired
    private KafkaContainer kafka;

    @Autowired
    private PostgreSQLContainer postgres;

    private final UUID transferId = UUID.randomUUID();
    private final UUID recipient = UUID.randomUUID();

    @Test
    void paymentCreatesNotificationForRecipient() {
        send(UUID.randomUUID(), "transfer.completed", payment(recipient));

        awaitNotification(recipient);

        assertThat(notificationsFor(recipient)).singleElement().satisfies(notification -> {
            assertThat(notification.transferId()).isEqualTo(transferId);
            assertThat(notification.amount()).isEqualTo(5_000);
            assertThat(notification.currency()).isEqualTo("GBP");
            assertThat(notification.completedAt()).isEqualTo(COMPLETED_AT);
            assertThat(notification.traceParent()).isEqualTo(TRACE_PARENT);
        });
    }

    @Test
    void sameEventTwiceCreatesOneNotification() {
        UUID eventId = UUID.randomUUID();
        send(eventId, "transfer.completed", payment(recipient));
        send(eventId, "transfer.completed", payment(recipient));

        awaitEverythingSentSoFar();

        assertThat(notificationsFor(recipient)).hasSize(1);
        assertThat(deadLetters()).isEmpty();
    }

    @Test
    void databaseRefusesSecondNotificationForSameEvent() {
        UUID eventId = UUID.randomUUID();
        var transfer = new TransferCompleted(transferId, "payment", recipient, 5_000, "GBP", COMPLETED_AT);
        notifications.save(new Notification(eventId, transfer, null, Instant.now()));

        assertThatThrownBy(() -> notifications.save(new Notification(eventId, transfer, null, Instant.now())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void otherEventsAreIgnored() {
        send(UUID.randomUUID(), "transfer.completed", payment(recipient).replace("\"payment\"", "\"test_deposit\""));
        send(UUID.randomUUID(), "transfer.reversed", payment(recipient));

        awaitEverythingSentSoFar();

        assertThat(notificationsFor(recipient)).isEmpty();
        assertThat(deadLetters()).isEmpty();
    }

    @Test
    void unreadableEventIsSetAsideWithoutBlockingLaterOnes(CapturedOutput output) {
        send(UUID.randomUUID(), "transfer.completed", "{\"amount\": \"secret-contents\"}");
        send(UUID.randomUUID(), "transfer.completed", payment(recipient));

        awaitNotification(recipient);

        assertThat(deadLetters()).extracting(ConsumerRecord::value).containsExactly("{\"amount\": \"secret-contents\"}");
        assertThat(output).contains("Event moved to the dead-letter topic").doesNotContain("secret-contents");
    }

    @Test
    void eventThatKeepsFailingIsRetriedThenSetAside() {
        String refusedByDatabase = payment(recipient).replace("5000", "0");
        send(UUID.randomUUID(), "transfer.completed", refusedByDatabase);

        awaitEverythingSentSoFar();

        assertThat(deadLetters()).extracting(ConsumerRecord::value).containsExactly(refusedByDatabase);
    }

    @Test
    void eventsWaitForTheDatabaseInsteadOfBeingSetAside() throws Exception {
        allowConnections(false);
        try {
            send(UUID.randomUUID(), "transfer.completed", payment(recipient));
            Thread.sleep(Duration.ofSeconds(5));
        } finally {
            allowConnections(true);
        }

        awaitNotification(recipient);

        assertThat(deadLetters()).isEmpty();
    }

    private void send(UUID eventId, String type, String payload) {
        var message = new ProducerRecord<>(TOPIC, transferId.toString(), payload);
        message.headers().add("event_id", eventId.toString().getBytes(UTF_8));
        message.headers().add("event_type", type.getBytes(UTF_8));
        message.headers().add("traceparent", TRACE_PARENT.getBytes(UTF_8));
        producer.send(message).join();
    }

    private String payment(UUID toAccountId) {
        return """
                {"transferId": "%s", "transferType": "payment", "fromAccountId": "%s", "toAccountId": "%s",
                 "amount": 5000, "currency": "GBP", "completedAt": "%s", "addedLater": true}
                """.formatted(transferId, UUID.randomUUID(), toAccountId, COMPLETED_AT);
    }

    private void awaitEverythingSentSoFar() {
        UUID marker = UUID.randomUUID();
        send(UUID.randomUUID(), "transfer.completed", payment(marker));
        awaitNotification(marker);
    }

    private void awaitNotification(UUID accountId) {
        await().atMost(Duration.ofSeconds(20)).ignoreException(CannotCreateTransactionException.class)
                .until(() -> !notificationsFor(accountId).isEmpty());
    }

    private List<Notification> notificationsFor(UUID accountId) {
        return notifications.findAll().stream()
                .filter(notification -> notification.accountId().equals(accountId))
                .toList();
    }

    private void allowConnections(boolean allowed) throws SQLException {
        String url = postgres.getJdbcUrl().replace("/" + postgres.getDatabaseName(), "/postgres");
        try (Connection connection = DriverManager.getConnection(url, postgres.getUsername(), postgres.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute("ALTER DATABASE %s ALLOW_CONNECTIONS %s".formatted(postgres.getDatabaseName(), allowed));
            if (!allowed) {
                statement.execute("SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '%s'"
                        .formatted(postgres.getDatabaseName()));
            }
        }
    }

    private List<ConsumerRecord<String, String>> deadLetters() {
        Map<String, Object> settings =
                Map.of("bootstrap.servers", kafka.getBootstrapServers(), "auto.offset.reset", "earliest");
        try (var consumer = new KafkaConsumer<>(settings, new StringDeserializer(), new StringDeserializer())) {
            var partition = new TopicPartition(TOPIC + "-dlt", 0);
            consumer.assign(List.of(partition));
            consumer.seekToBeginning(List.of(partition));
            long end = consumer.endOffsets(List.of(partition)).get(partition);
            List<ConsumerRecord<String, String>> found = new ArrayList<>();
            while (consumer.position(partition) < end) {
                consumer.poll(Duration.ofMillis(200)).forEach(message -> {
                    if (message.key().equals(transferId.toString())) {
                        found.add(message);
                    }
                });
            }
            return found;
        }
    }
}
