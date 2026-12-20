package io.github.alukedev.ledger.login;

import io.github.alukedev.ledger.security.SecretToken;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class PasswordResetLinkRepository {

    private final JdbcClient jdbc;

    PasswordResetLinkRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    boolean saveUnlessRecentlySent(
            String email, SecretToken token, Instant now, Duration lifetime, Duration cooldown) {
        return jdbc.sql("""
                        INSERT INTO password_reset_links (email, token_hash, created_at, expires_at)
                        VALUES (:email, :tokenHash, :now, :expiresAt)
                        ON CONFLICT (email) DO UPDATE
                        SET token_hash = excluded.token_hash,
                            created_at = excluded.created_at,
                            expires_at = excluded.expires_at
                        WHERE password_reset_links.created_at <= :cooldownStart
                        """)
                .param("email", email)
                .param("tokenHash", token.hash())
                .param("now", utc(now))
                .param("expiresAt", utc(now.plus(lifetime)))
                .param("cooldownStart", utc(now.minus(cooldown)))
                .update() == 1;
    }

    boolean isUsable(SecretToken token, Instant now) {
        return jdbc.sql("""
                        SELECT EXISTS (
                            SELECT 1 FROM password_reset_links
                            WHERE token_hash = :tokenHash AND expires_at > :now
                        )
                        """)
                .param("tokenHash", token.hash())
                .param("now", utc(now))
                .query(Boolean.class)
                .single();
    }

    Optional<String> consume(SecretToken token, Instant now) {
        return jdbc.sql("""
                        DELETE FROM password_reset_links
                        WHERE token_hash = :tokenHash AND expires_at > :now
                        RETURNING email
                        """)
                .param("tokenHash", token.hash())
                .param("now", utc(now))
                .query(String.class)
                .optional();
    }

    void deleteExpired(Instant now) {
        jdbc.sql("DELETE FROM password_reset_links WHERE expires_at <= :now").param("now", utc(now)).update();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
