package io.github.alukedev.ledger.login;

import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class ExpiredLoginDataCleanup {

    private final SessionRepository sessions;
    private final TrustedDeviceRepository devices;
    private final LoginAttemptLimiter limiter;

    ExpiredLoginDataCleanup(
            SessionRepository sessions,
            TrustedDeviceRepository devices,
            LoginAttemptLimiter limiter) {
        this.sessions = sessions;
        this.devices = devices;
        this.limiter = limiter;
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)
    void deleteExpired() {
        Instant now = Instant.now();
        sessions.deleteExpired(now);
        devices.deleteExpired(now);
        limiter.deleteExpired(now);
    }
}
