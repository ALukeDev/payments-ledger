package io.github.alukedev.ledger.security;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class RateLimiter {

    private final JdbcClient jdbc;

    RateLimiter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void check(String subject, int limit, Duration window, Instant now) {
        Attempts current = jdbc.sql("""
                        INSERT INTO login_attempts (subject_hash, attempts, window_ends)
                        VALUES (:subject, 1, :windowEnds)
                        ON CONFLICT (subject_hash) DO UPDATE
                        SET attempts = CASE WHEN login_attempts.window_ends <= :now THEN 1
                                            ELSE login_attempts.attempts + 1 END,
                            window_ends = CASE WHEN login_attempts.window_ends <= :now THEN excluded.window_ends
                                               ELSE login_attempts.window_ends END
                        RETURNING attempts, window_ends
                        """)
                .param("subject", hash(subject))
                .param("windowEnds", now.plus(window).atOffset(ZoneOffset.UTC))
                .param("now", now.atOffset(ZoneOffset.UTC))
                .query(Attempts.class)
                .single();
        if (current.attempts() > limit) {
            throw new TooManyAttemptsException(Duration.between(now, current.windowEnds()));
        }
    }

    public void clear(String subject) {
        jdbc.sql("DELETE FROM login_attempts WHERE subject_hash = :subject").param("subject", hash(subject)).update();
    }

    public void deleteExpired(Instant now) {
        jdbc.sql("DELETE FROM login_attempts WHERE window_ends <= :now")
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    private static byte[] hash(String subject) {
        return new SecretToken(subject).hash();
    }

    record Attempts(int attempts, Instant windowEnds) {
    }
}
