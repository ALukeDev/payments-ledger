package io.github.alukedev.ledger.outbox;

import static io.github.alukedev.ledger.database.Timestamps.utc;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class OutboxRepository {

    private final JdbcClient jdbc;

    OutboxRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void save(String eventType, UUID messageKey, String payload, @Nullable String traceParent, Instant now) {
        jdbc.sql("""
                        INSERT INTO outbox (event_type, message_key, payload, trace_parent, created_at)
                        VALUES (:type, :key, CAST(:payload AS jsonb), :traceParent, :now)
                        """)
                .param("type", eventType)
                .param("key", messageKey)
                .param("payload", payload)
                .param("traceParent", traceParent)
                .param("now", utc(now))
                .update();
    }

    boolean lockForPublishing() {
        return jdbc.sql("SELECT pg_try_advisory_xact_lock(hashtext('outbox-relay'))").query(Boolean.class).single();
    }

    List<StoredEvent> findUnpublished(int limit) {
        return jdbc.sql("""
                        SELECT id, event_type, message_key, payload::text AS payload, trace_parent FROM outbox
                        WHERE published_at IS NULL
                        ORDER BY id
                        LIMIT :limit
                        """)
                .param("limit", limit)
                .query(StoredEvent.class)
                .list();
    }

    void markPublished(List<UUID> ids, Instant now) {
        jdbc.sql("UPDATE outbox SET published_at = :now WHERE id IN (:ids)")
                .param("now", utc(now))
                .param("ids", ids)
                .update();
    }

    Optional<Instant> oldestUnpublished() {
        return jdbc.sql("SELECT created_at FROM outbox WHERE published_at IS NULL ORDER BY id LIMIT 1")
                .query(OffsetDateTime.class)
                .optional()
                .map(OffsetDateTime::toInstant);
    }

    void deletePublishedBefore(Duration retention, Instant now) {
        jdbc.sql("DELETE FROM outbox WHERE published_at <= :cutoff")
                .param("cutoff", utc(now.minus(retention)))
                .update();
    }
}
