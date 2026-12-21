package io.github.alukedev.ledger.security;

import static io.github.alukedev.ledger.database.Timestamps.utc;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

public abstract class LinkRepository {

    public enum Table {
        REGISTRATION_LINKS("registration_links"),
        PASSWORD_RESET_LINKS("password_reset_links");

        private final String sqlName;

        Table(String sqlName) {
            this.sqlName = sqlName;
        }
    }

    private final JdbcClient jdbc;
    private final String table;

    protected LinkRepository(JdbcClient jdbc, Table table) {
        this.jdbc = jdbc;
        this.table = table.sqlName;
    }

    public boolean saveUnlessRecentlySent(
            String email, SecretToken token, Instant now, Duration lifetime, Duration cooldown) {
        return jdbc.sql("""
                        INSERT INTO %1$s (email, token_hash, created_at, expires_at)
                        VALUES (:email, :tokenHash, :now, :expiresAt)
                        ON CONFLICT (email) DO UPDATE
                        SET token_hash = excluded.token_hash,
                            created_at = excluded.created_at,
                            expires_at = excluded.expires_at
                        WHERE %1$s.created_at <= :cooldownStart
                        """.formatted(table))
                .param("email", email)
                .param("tokenHash", token.hash())
                .param("now", utc(now))
                .param("expiresAt", utc(now.plus(lifetime)))
                .param("cooldownStart", utc(now.minus(cooldown)))
                .update() == 1;
    }

    public boolean isUsable(SecretToken token, Instant now) {
        return jdbc.sql("""
                        SELECT EXISTS (
                            SELECT 1 FROM %s
                            WHERE token_hash = :tokenHash AND expires_at > :now
                        )
                        """.formatted(table))
                .param("tokenHash", token.hash())
                .param("now", utc(now))
                .query(Boolean.class)
                .single();
    }

    public Optional<String> consume(SecretToken token, Instant now) {
        return jdbc.sql("""
                        DELETE FROM %s
                        WHERE token_hash = :tokenHash AND expires_at > :now
                        RETURNING email
                        """.formatted(table))
                .param("tokenHash", token.hash())
                .param("now", utc(now))
                .query(String.class)
                .optional();
    }

    public void deleteExpired(Instant now) {
        jdbc.sql("DELETE FROM %s WHERE expires_at <= :now".formatted(table)).param("now", utc(now)).update();
    }
}
