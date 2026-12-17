package io.github.alukedev.ledger.login;

import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class ExpiredLoginDataCleanup {

    private final SessionRepository sessions;
    private final LoginAttemptLimiter limiter;

    ExpiredLoginDataCleanup(SessionRepository sessions, LoginAttemptLimiter limiter) {
        this.sessions = sessions;
        this.limiter = limiter;
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)
    void deleteExpired() {
        Instant now = Instant.now();
        sessions.deleteExpired(now);
        limiter.deleteExpired(now);
    }
}
