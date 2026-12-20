package io.github.alukedev.ledger.transfer;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class ExpiredIdempotencyKeyCleanup {

    private final IdempotencyKeyRepository keys;
    private final Duration keyLifetime;

    ExpiredIdempotencyKeyCleanup(
            IdempotencyKeyRepository keys, @Value("${ledger.idempotency.key-lifetime}") Duration keyLifetime) {
        this.keys = keys;
        this.keyLifetime = keyLifetime;
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)
    void deleteExpired() {
        keys.deleteOlderThan(keyLifetime, Instant.now());
    }
}
