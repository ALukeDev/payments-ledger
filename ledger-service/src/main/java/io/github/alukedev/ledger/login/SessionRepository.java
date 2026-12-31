package io.github.alukedev.ledger.login;

import static io.github.alukedev.ledger.database.Timestamps.utc;

import io.github.alukedev.ledger.security.CurrentSession;
import io.github.alukedev.ledger.security.SecretToken;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class SessionRepository {

    private final JdbcClient jdbc;
    private final LoginProperties properties;

    SessionRepository(JdbcClient jdbc, LoginProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    void create(SecretToken token, UUID userId, Instant now) {
        jdbc.sql("""
                        INSERT INTO sessions (token_hash, user_id, created_at, last_active_at, authenticated_at, expires_at)
                        VALUES (:tokenHash, :userId, :now, :now, :now, :expiresAt)
                        """)
                .param("tokenHash", token.hash())
                .param("userId", userId)
                .param("now", utc(now))
                .param("expiresAt", utc(now.plus(properties.sessionLifetime())))
                .update();
    }

    Optional<CurrentSession> findActive(SecretToken token, Instant now) {
        Optional<ActiveSession> session = jdbc.sql("""
                        SELECT user_id, last_active_at, authenticated_at FROM sessions
                        WHERE token_hash = :tokenHash AND expires_at > :now AND last_active_at > :idleSince
                        """)
                .param("tokenHash", token.hash())
                .param("now", utc(now))
                .param("idleSince", utc(now.minus(properties.idleTimeout())))
                .query(ActiveSession.class)
                .optional();
        session.filter(active -> active.lastActiveAt().isBefore(now.minus(properties.activityInterval())))
                .ifPresent(active -> recordActivity(token, now));
        return session.map(active -> new CurrentSession(active.userId(), token, active.authenticatedAt()));
    }

    Optional<Instant> replaceAfterReauthentication(SecretToken token, SecretToken replacement, Instant now) {
        return jdbc.sql("""
                        UPDATE sessions SET token_hash = :replacementHash, authenticated_at = :now, last_active_at = :now
                        WHERE token_hash = :tokenHash
                        RETURNING expires_at
                        """)
                .param("replacementHash", replacement.hash())
                .param("now", utc(now))
                .param("tokenHash", token.hash())
                .query(Instant.class)
                .optional();
    }

    void delete(SecretToken token) {
        jdbc.sql("DELETE FROM sessions WHERE token_hash = :tokenHash").param("tokenHash", token.hash()).update();
    }

    void deleteAll(UUID userId) {
        jdbc.sql("DELETE FROM sessions WHERE user_id = :userId").param("userId", userId).update();
    }

    void deleteExpired(Instant now) {
        jdbc.sql("DELETE FROM sessions WHERE expires_at <= :now OR last_active_at <= :idleSince")
                .param("now", utc(now))
                .param("idleSince", utc(now.minus(properties.idleTimeout())))
                .update();
    }

    private void recordActivity(SecretToken token, Instant now) {
        jdbc.sql("UPDATE sessions SET last_active_at = :now WHERE token_hash = :tokenHash")
                .param("now", utc(now))
                .param("tokenHash", token.hash())
                .update();
    }

    record ActiveSession(UUID userId, Instant lastActiveAt, Instant authenticatedAt) {
    }
}
