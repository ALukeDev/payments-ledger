package io.github.alukedev.ledger.transfer;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class PaymentLimiter {

    private final int paymentsPerAccount;
    private final Duration longestWait;
    private final ConcurrentMap<UUID, Places> accounts = new ConcurrentHashMap<>();

    PaymentLimiter(
            @Value("${ledger.payments.at-once-per-account}") int paymentsPerAccount,
            @Value("${ledger.payments.longest-wait}") Duration longestWait) {
        this.paymentsPerAccount = paymentsPerAccount;
        this.longestWait = longestWait;
    }

    <T> T run(UUID from, UUID to, Supplier<T> payment) {
        long deadline = System.nanoTime() + longestWait.toNanos();
        UUID first = from.compareTo(to) < 0 ? from : to;
        UUID second = first.equals(from) ? to : from;
        return withPlace(first, deadline, () -> withPlace(second, deadline, payment));
    }

    int trackedAccounts() {
        return accounts.size();
    }

    private <T> T withPlace(UUID account, long deadline, Supplier<T> payment) {
        Places places = accounts.compute(account, (id, existing) -> {
            Places current = existing == null ? new Places(new Semaphore(paymentsPerAccount, true), 0) : existing;
            return new Places(current.free(), current.users() + 1);
        });
        try {
            if (!acquire(places.free(), deadline)) {
                throw new AccountBusyException();
            }
            try {
                return payment.get();
            } finally {
                places.free().release();
            }
        } finally {
            accounts.computeIfPresent(account, (id, current) ->
                    current.users() == 1 ? null : new Places(current.free(), current.users() - 1));
        }
    }

    private static boolean acquire(Semaphore free, long deadline) {
        try {
            return free.tryAcquire(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private record Places(Semaphore free, int users) {
    }
}
