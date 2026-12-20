package io.github.alukedev.ledger.transfer;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class IdempotencyKeyRepository {

    private final JdbcClient jdbc;

    IdempotencyKeyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    boolean claim(UUID userId, String key, byte[] requestHash, Instant now) {
        return jdbc.sql("""
                        INSERT INTO idempotency_keys (user_id, key, request_hash, created_at)
                        VALUES (:userId, :key, :requestHash, :now)
                        ON CONFLICT (user_id, key) DO NOTHING
                        """)
                .param("userId", userId)
                .param("key", key)
                .param("requestHash", requestHash)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update() == 1;
    }

    Optional<StoredKey> find(UUID userId, String key) {
        return jdbc.sql("""
                        SELECT request_hash, response_status, response_body FROM idempotency_keys
                        WHERE user_id = :userId AND key = :key
                        """)
                .param("userId", userId)
                .param("key", key)
                .query(StoredKey.class)
                .optional();
    }

    void saveResponse(UUID userId, String key, StoredResponse response) {
        jdbc.sql("""
                        UPDATE idempotency_keys SET response_status = :status, response_body = :body
                        WHERE user_id = :userId AND key = :key
                        """)
                .param("status", response.status())
                .param("body", response.body())
                .param("userId", userId)
                .param("key", key)
                .update();
    }

    void deleteOlderThan(Duration lifetime, Instant now) {
        jdbc.sql("DELETE FROM idempotency_keys WHERE created_at <= :cutoff")
                .param("cutoff", now.minus(lifetime).atOffset(ZoneOffset.UTC))
                .update();
    }

    record StoredKey(byte[] requestHash, int responseStatus, String responseBody) {

        StoredResponse response() {
            return new StoredResponse(responseStatus, responseBody);
        }
    }
}
