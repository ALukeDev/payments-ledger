package io.github.alukedev.ledger.account;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class Reconciliation {

    private static final Logger log = LoggerFactory.getLogger(Reconciliation.class);
    private static final int MAX_REPORTED_ACCOUNTS = 100;

    private final ReconciliationRepository reconciliation;
    private final TransactionOperations transactions;
    private final TransactionTemplate snapshot;
    private final Duration checkpointAge;
    private final AtomicLong unbalancedAmount = new AtomicLong();
    private final AtomicLong mismatchedAccounts = new AtomicLong();
    private final AtomicLong changedCheckpoints = new AtomicLong();

    Reconciliation(
            ReconciliationRepository reconciliation,
            PlatformTransactionManager transactionManager,
            @Value("${ledger.reconciliation.checkpoint-age}") Duration checkpointAge,
            MeterRegistry meters) {
        this.reconciliation = reconciliation;
        this.transactions = new TransactionTemplate(transactionManager);
        this.snapshot = new TransactionTemplate(transactionManager);
        this.snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.snapshot.setReadOnly(true);
        this.checkpointAge = checkpointAge;
        Gauge.builder("ledger.reconciliation.unbalanced.amount", unbalancedAmount, AtomicLong::get)
                .description("Sum of all entries in pence, which should be zero")
                .register(meters);
        Gauge.builder("ledger.reconciliation.mismatched.accounts", mismatchedAccounts, AtomicLong::get)
                .description("Accounts whose cached balance differs from their entries")
                .register(meters);
        Gauge.builder("ledger.reconciliation.changed.checkpoints", changedCheckpoints, AtomicLong::get)
                .description("Accounts whose old entries no longer add up to their checkpoint")
                .register(meters);
    }

    @Scheduled(fixedRateString = "${ledger.reconciliation.interval}",
            initialDelayString = "${ledger.reconciliation.interval}")
    void run() {
        transactions.executeWithoutResult(transaction -> reconciliation.lockBoundary()
                .ifPresent(boundary -> reconciliation.moveBoundary(boundary, checkpointAge)));

        Balances balances = snapshot.execute(transaction -> {
            UUID boundary = reconciliation.boundary();
            return new Balances(
                    reconciliation.total(boundary), reconciliation.accountsWithWrongBalance(boundary));
        });
        long total = balances.total();
        List<UUID> mismatched = balances.mismatched();

        unbalancedAmount.set(total);
        mismatchedAccounts.set(mismatched.size());
        if (total != 0) {
            log.atError().addKeyValue("unbalanced_amount", total).log("Ledger entries do not sum to zero");
        }
        report(mismatched, "Cached balance does not match entries");
    }

    @Scheduled(cron = "${ledger.reconciliation.full-check}", zone = "UTC")
    void checkHistory() {
        transactions.executeWithoutResult(transaction -> reconciliation.lockBoundary().ifPresent(boundary -> {
            List<UUID> changed = reconciliation.accountsWithWrongCheckpoint(boundary);
            changedCheckpoints.set(changed.size());
            report(changed, "Old entries do not match their checkpoint");
        }));
    }

    private static void report(List<UUID> accounts, String message) {
        accounts.stream().limit(MAX_REPORTED_ACCOUNTS)
                .forEach(accountId -> log.atError().addKeyValue("account_id", accountId).log(message));
    }

    private record Balances(long total, List<UUID> mismatched) {
    }
}
