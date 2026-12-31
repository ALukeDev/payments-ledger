package io.github.alukedev.ledger.outbox;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.alukedev.ledger.IntegrationTest;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;
import org.testcontainers.kafka.KafkaContainer;

@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class OutboxRelayTest {

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private Outbox outbox;

    @Autowired
    private OutboxRepository events;

    @Autowired
    private OutboxAge age;

    @Autowired
    private PublishedEventCleanup cleanup;

    @Autowired
    private OutboxProperties properties;

    @Autowired
    private KafkaContainer kafka;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private TransactionOperations transactions;

    @Autowired
    private MeterRegistry meters;

    @Autowired
    private Tracer tracer;

    private UUID key;

    @BeforeEach
    void publishEverythingLeftByOtherTests() {
        relay.run();
        key = UUID.randomUUID();
    }

    @Test
    void publishesEachEventOnce() {
        UUID id = add(key, "first");

        relay.run();
        relay.run();

        assertThat(messages(key)).singleElement().satisfies(message -> {
            assertThat(message.value()).isEqualTo("{\"text\": \"first\"}");
            assertThat(header(message, "event_id")).isEqualTo(id.toString());
            assertThat(header(message, "event_type")).isEqualTo("test.happened");
        });
        assertThat(isPublished(id)).isTrue();
    }

    @Test
    void eventCarriesTheTraceOfTheRequestThatWroteIt() {
        UUID untracedKey = UUID.randomUUID();
        Span request = tracer.nextSpan().start();
        try (var scope = tracer.withSpan(request)) {
            add(key, "traced");
        } finally {
            request.end();
        }
        add(untracedKey, "untraced");

        relay.run();

        assertThat(messages(key)).singleElement()
                .satisfies(message -> assertThat(header(message, "traceparent")).contains(request.context().traceId()));
        assertThat(messages(untracedKey)).singleElement()
                .satisfies(message -> assertThat(message.headers().lastHeader("traceparent")).isNull());
    }

    @Test
    void publishesMoreThanOneBatchInOneRun() {
        jdbc.sql("""
                        INSERT INTO outbox (event_type, message_key, payload, created_at)
                        SELECT 'test.happened', gen_random_uuid(), '{}', now() FROM generate_series(1, :count)
                        """)
                .param("count", properties.batchSize() + 1)
                .update();

        relay.run();

        assertThat(events.oldestUnpublished()).isEmpty();
    }

    @Test
    void publishesEventCommittedAfterLaterEvent() throws Exception {
        UUID laterKey = UUID.randomUUID();
        CountDownLatch added = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> slow = executor.submit(() -> transactions.executeWithoutResult(transaction -> {
                outbox.add(new TestEvent(key, "slow"), Instant.now());
                added.countDown();
                awaitQuietly(commit);
            }));
            added.await();
            try {
                add(laterKey, "fast");
                relay.run();
                assertThat(messages(laterKey)).hasSize(1);
                assertThat(messages(key)).isEmpty();
            } finally {
                commit.countDown();
            }
            slow.get();
        }

        relay.run();

        assertThat(messages(key)).hasSize(1);
    }

    @Test
    void onlyOneInstancePublishesAtATime() throws Exception {
        UUID id = add(key, "first");
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            transactions.executeWithoutResult(transaction -> {
                assertThat(events.lockForPublishing()).isTrue();
                waitFor(executor.submit(relay::run));
            });
        }
        assertThat(isPublished(id)).isFalse();

        relay.run();

        assertThat(messages(key)).hasSize(1);
    }

    @Test
    void eventIsSentAgainWithTheSameIdIfRecordingItFails() {
        UUID id = add(key, "first");
        jdbc.sql("ALTER TABLE outbox ADD CONSTRAINT refuse_test_event CHECK (id <> '%s' OR published_at IS NULL) NOT VALID"
                .formatted(id)).update();
        try {
            assertThatThrownBy(relay::run).isInstanceOf(DataAccessException.class);
        } finally {
            jdbc.sql("ALTER TABLE outbox DROP CONSTRAINT refuse_test_event").update();
        }

        relay.run();

        assertThat(messages(key)).extracting(message -> header(message, "event_id"))
                .containsExactly(id.toString(), id.toString());
    }

    @Test
    void refusedEventHoldsBackOnlyItsOwnKeyAndIsNotLogged(CapturedOutput output) {
        UUID otherKey = UUID.randomUUID();
        UUID refused = add(key, "x".repeat(2_000_000));
        try {
            UUID next = add(key, "next");
            add(otherKey, "other");

            relay.run();

            assertThat(messages(otherKey)).hasSize(1);
            assertThat(isPublished(refused)).isFalse();
            assertThat(isPublished(next)).isFalse();
            assertThat(output).contains("1 events could not be published").doesNotContain(key.toString(), "xxxxxxxxxx");
        } finally {
            jdbc.sql("DELETE FROM outbox WHERE id = :id").param("id", refused).update();
        }

        relay.run();

        assertThat(messages(key)).hasSize(1);
    }

    @Test
    void eventsWaitWhileKafkaIsDownAndArePublishedWhenItReturns() {
        UUID id;
        kafka.getDockerClient().pauseContainerCmd(kafka.getContainerId()).exec();
        try {
            id = add(key, "first");
            jdbc.sql("UPDATE outbox SET created_at = created_at - interval '1 minute' WHERE id = :id")
                    .param("id", id).update();

            relay.run();
            age.measure();

            assertThat(isPublished(id)).isFalse();
            assertThat(oldestAge()).isGreaterThanOrEqualTo(60);
        } finally {
            kafka.getDockerClient().unpauseContainerCmd(kafka.getContainerId()).exec();
        }

        relay.run();
        age.measure();

        assertThat(messages(key)).isNotEmpty();
        assertThat(isPublished(id)).isTrue();
        assertThat(oldestAge()).isZero();
    }

    @Test
    void cleanupDeletesOnlyEventsPublishedLongAgo() {
        Instant old = Instant.now().minus(properties.retention()).minusSeconds(60);
        UUID publishedLongAgo = add(key, "old");
        UUID publishedNow = add(key, "new");
        UUID neverPublished = add(key, "waiting");
        jdbc.sql("UPDATE outbox SET created_at = created_at - interval '1 year' WHERE id = :id")
                .param("id", neverPublished).update();
        events.markPublished(List.of(publishedLongAgo), old);
        events.markPublished(List.of(publishedNow), Instant.now());

        cleanup.deletePublished();

        assertThat(jdbc.sql("SELECT id FROM outbox WHERE message_key = :key").param("key", key)
                .query(UUID.class).list()).containsExactlyInAnyOrder(publishedNow, neverPublished);
    }

    private UUID add(UUID messageKey, String text) {
        transactions.executeWithoutResult(
                transaction -> outbox.add(new TestEvent(messageKey, text), Instant.now()));
        return jdbc.sql("SELECT id FROM outbox WHERE message_key = :key ORDER BY id DESC LIMIT 1")
                .param("key", messageKey)
                .query(UUID.class).single();
    }

    private boolean isPublished(UUID id) {
        return jdbc.sql("SELECT published_at IS NOT NULL FROM outbox WHERE id = :id")
                .param("id", id)
                .query(Boolean.class).single();
    }

    private double oldestAge() {
        return meters.get("ledger.outbox.oldest.unpublished.age").gauge().value();
    }

    private List<ConsumerRecord<String, String>> messages(UUID messageKey) {
        Map<String, Object> settings = Map.of("bootstrap.servers", kafka.getBootstrapServers());
        try (var consumer = new KafkaConsumer<>(settings, new StringDeserializer(), new StringDeserializer())) {
            List<TopicPartition> partitions = consumer.partitionsFor(properties.topic()).stream()
                    .map(partition -> new TopicPartition(partition.topic(), partition.partition()))
                    .toList();
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);
            Map<TopicPartition, Long> ends = consumer.endOffsets(partitions);
            List<ConsumerRecord<String, String>> found = new ArrayList<>();
            while (partitions.stream().anyMatch(partition -> consumer.position(partition) < ends.get(partition))) {
                consumer.poll(Duration.ofMillis(200)).forEach(message -> {
                    if (message.key().equals(messageKey.toString())) {
                        found.add(message);
                    }
                });
            }
            return found;
        }
    }

    private static String header(ConsumerRecord<String, String> message, String name) {
        return new String(message.headers().lastHeader(name).value(), UTF_8);
    }

    private static void waitFor(Future<?> run) {
        try {
            run.get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private record TestEvent(UUID messageKey, String text) implements Event {

        @Override
        public String eventType() {
            return "test.happened";
        }
    }
}
