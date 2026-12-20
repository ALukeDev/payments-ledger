package io.github.alukedev.ledger.login;

import io.github.alukedev.ledger.security.SecretToken;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class TrustedDeviceRepository {

    private final JdbcClient jdbc;
    private final LoginProperties properties;

    TrustedDeviceRepository(JdbcClient jdbc, LoginProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    void create(SecretToken token, UUID userId, Instant now) {
        jdbc.sql("""
                        INSERT INTO trusted_devices (token_hash, user_id, created_at, last_used_at, expires_at)
                        VALUES (:tokenHash, :userId, :now, :now, :expiresAt)
                        """)
                .param("tokenHash", token.hash())
                .param("userId", userId)
                .param("now", utc(now))
                .param("expiresAt", utc(now.plus(properties.deviceLifetime())))
                .update();
    }

    boolean isTrustedFor(SecretToken token, String email, Instant now) {
        return jdbc.sql("""
                        SELECT EXISTS (
                            SELECT 1 FROM trusted_devices d JOIN users u ON u.id = d.user_id
                            WHERE d.token_hash = :tokenHash AND u.email = :email
                              AND d.expires_at > :now AND d.last_used_at > :idleSince
                        )
                        """)
                .param("tokenHash", token.hash())
                .param("email", email)
                .param("now", utc(now))
                .param("idleSince", utc(now.minus(properties.deviceIdleTimeout())))
                .query(Boolean.class)
                .single();
    }

    void recordUse(SecretToken token, Instant now) {
        jdbc.sql("UPDATE trusted_devices SET last_used_at = :now WHERE token_hash = :tokenHash")
                .param("now", utc(now))
                .param("tokenHash", token.hash())
                .update();
    }

    void deleteAll(UUID userId) {
        jdbc.sql("DELETE FROM trusted_devices WHERE user_id = :userId").param("userId", userId).update();
    }

    void deleteExpired(Instant now) {
        jdbc.sql("DELETE FROM trusted_devices WHERE expires_at <= :now OR last_used_at <= :idleSince")
                .param("now", utc(now))
                .param("idleSince", utc(now.minus(properties.deviceIdleTimeout())))
                .update();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
