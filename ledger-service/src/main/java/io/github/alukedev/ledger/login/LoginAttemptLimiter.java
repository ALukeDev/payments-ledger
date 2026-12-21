package io.github.alukedev.ledger.login;

import io.github.alukedev.ledger.security.RateLimiter;
import io.github.alukedev.ledger.security.SecretToken;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class LoginAttemptLimiter {

    private final RateLimiter limiter;
    private final LoginProperties properties;

    LoginAttemptLimiter(RateLimiter limiter, LoginProperties properties) {
        this.limiter = limiter;
        this.properties = properties;
    }

    void recordAttempt(String email, String ipAddress, Instant now) {
        limiter.check("ip:" + ipAddress, properties.attemptsPerIpAddress(), properties.attemptWindow(), now);
        limiter.check("account:" + email, properties.attemptsPerAccount(), properties.attemptWindow(), now);
    }

    void recordTrustedDeviceAttempt(SecretToken device, String ipAddress, Instant now) {
        limiter.check("ip:" + ipAddress, properties.attemptsPerIpAddress(), properties.attemptWindow(), now);
        limiter.check("device:" + device.value(), properties.attemptsPerAccount(), properties.attemptWindow(), now);
    }

    public void clearAccount(String email) {
        limiter.clear("account:" + email);
    }

    void clearDevice(SecretToken device) {
        limiter.clear("device:" + device.value());
    }

    void deleteExpired(Instant now) {
        limiter.deleteExpired(now);
    }
}
