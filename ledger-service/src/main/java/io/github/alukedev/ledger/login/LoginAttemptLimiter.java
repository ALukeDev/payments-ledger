package io.github.alukedev.ledger.login;

import io.github.alukedev.ledger.security.SecretToken;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class LoginAttemptLimiter {

    private final JdbcClient jdbc;
    private final LoginProperties properties;

    LoginAttemptLimiter(JdbcClient jdbc, LoginProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    void recordAttempt(String email, String ipAddress, Instant now) {
        check(ipAddressSubject(ipAddress), properties.attemptsPerIpAddress(), now);
        check(accountSubject(email), properties.attemptsPerAccount(), now);
    }

    void recordTrustedDeviceAttempt(SecretToken device, String ipAddress, Instant now) {
        check(ipAddressSubject(ipAddress), properties.attemptsPerIpAddress(), now);
        check(deviceSubject(device), properties.attemptsPerAccount(), now);
    }

    void clearAccount(String email) {
        clear(accountSubject(email));
    }

    void clearDevice(SecretToken device) {
        clear(deviceSubject(device));
    }

    private void clear(byte[] subject) {
        jdbc.sql("DELETE FROM login_attempts WHERE subject_hash = :subject").param("subject", subject).update();
    }

    void deleteExpired(Instant now) {
        jdbc.sql("DELETE FROM login_attempts WHERE window_ends <= :now")
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    private void check(byte[] subject, int limit, Instant now) {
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
                .param("subject", subject)
                .param("windowEnds", now.plus(properties.attemptWindow()).atOffset(ZoneOffset.UTC))
                .param("now", now.atOffset(ZoneOffset.UTC))
                .query(Attempts.class)
                .single();
        if (current.attempts() > limit) {
            throw new TooManyAttemptsException(Duration.between(now, current.windowEnds()));
        }
    }

    private static byte[] accountSubject(String email) {
        return new SecretToken("account:" + email).hash();
    }

    private static byte[] deviceSubject(SecretToken device) {
        return new SecretToken("device:" + device.value()).hash();
    }

    private static byte[] ipAddressSubject(String ipAddress) {
        return new SecretToken("ip:" + ipAddress).hash();
    }

    record Attempts(int attempts, Instant windowEnds) {
    }
}
