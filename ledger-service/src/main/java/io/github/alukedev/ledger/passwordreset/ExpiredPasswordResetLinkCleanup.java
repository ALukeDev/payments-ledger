package io.github.alukedev.ledger.passwordreset;

import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class ExpiredPasswordResetLinkCleanup {

    private final PasswordResetLinkRepository links;

    ExpiredPasswordResetLinkCleanup(PasswordResetLinkRepository links) {
        this.links = links;
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)
    void deleteExpired() {
        links.deleteExpired(Instant.now());
    }
}
