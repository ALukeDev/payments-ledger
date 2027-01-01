package io.github.alukedev.ledger.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class PaymentLimiterTest {

    private static final int LIMIT = 2;

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final CountDownLatch finish = new CountDownLatch(1);
    private final UUID busy = UUID.randomUUID();

    @AfterEach
    void stop() {
        finish.countDown();
        executor.close();
    }

    @Test
    void refusesPaymentsOverTheLimitInEitherDirection() throws Exception {
        PaymentLimiter limiter = new PaymentLimiter(LIMIT, Duration.ofMillis(20));
        occupy(limiter);

        assertThatExceptionOfType(AccountBusyException.class)
                .isThrownBy(() -> limiter.run(UUID.randomUUID(), busy, () -> "paid"));
        assertThatExceptionOfType(AccountBusyException.class)
                .isThrownBy(() -> limiter.run(busy, UUID.randomUUID(), () -> "paid"));
        assertThat(limiter.run(UUID.randomUUID(), UUID.randomUUID(), () -> "paid")).isEqualTo("paid");
    }

    @Test
    void waitingPaymentRunsWhenAPlaceIsFree() throws Exception {
        PaymentLimiter limiter = new PaymentLimiter(LIMIT, Duration.ofSeconds(10));
        occupy(limiter);
        Future<String> waiting = executor.submit(() -> limiter.run(UUID.randomUUID(), busy, () -> "paid"));

        assertThat(waiting).isNotDone();
        finish.countDown();

        assertThat(waiting).succeedsWithin(Duration.ofSeconds(5)).isEqualTo("paid");
    }

    @Test
    void failedAndRefusedPaymentsGiveTheirPlacesBack() throws Exception {
        PaymentLimiter limiter = new PaymentLimiter(LIMIT, Duration.ofMillis(20));
        for (int i = 0; i < LIMIT + 1; i++) {
            assertThatExceptionOfType(IllegalStateException.class)
                    .isThrownBy(() -> limiter.run(UUID.randomUUID(), busy, () -> {
                        throw new IllegalStateException();
                    }));
        }
        List<Future<String>> payments = occupy(limiter);
        assertThatExceptionOfType(AccountBusyException.class)
                .isThrownBy(() -> limiter.run(UUID.randomUUID(), busy, () -> "paid"));
        finish.countDown();
        for (Future<String> payment : payments) {
            payment.get();
        }

        assertThat(limiter.run(UUID.randomUUID(), busy, () -> "paid")).isEqualTo("paid");
        assertThat(limiter.trackedAccounts()).isZero();
    }

    private List<Future<String>> occupy(PaymentLimiter limiter) throws InterruptedException {
        CountDownLatch started = new CountDownLatch(LIMIT);
        List<Future<String>> payments = new ArrayList<>();
        for (int i = 0; i < LIMIT; i++) {
            payments.add(executor.submit(() -> limiter.run(UUID.randomUUID(), busy, () -> {
                started.countDown();
                try {
                    finish.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return "paid";
            })));
        }
        started.await();
        return payments;
    }
}
