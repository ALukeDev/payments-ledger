package io.github.alukedev.ledger.account;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class Reconciliation {

    private static final Logger log = LoggerFactory.getLogger(Reconciliation.class);
    private static final int MAX_REPORTED_ACCOUNTS = 100;

    private final JdbcClient jdbc;
    private final AtomicLong unbalancedAmount = new AtomicLong();
    private final AtomicLong mismatchedAccounts = new AtomicLong();

    Reconciliation(JdbcClient jdbc, MeterRegistry meters) {
        this.jdbc = jdbc;
        Gauge.builder("ledger.reconciliation.unbalanced.amount", unbalancedAmount, AtomicLong::get)
                .description("Sum of all entries in pence, which should be zero")
                .register(meters);
        Gauge.builder("ledger.reconciliation.mismatched.accounts", mismatchedAccounts, AtomicLong::get)
                .description("Accounts whose cached balance differs from their entries")
                .register(meters);
    }

    @Scheduled(fixedDelayString = "${ledger.reconciliation.interval}",
            initialDelayString = "${ledger.reconciliation.interval}")
    void run() {
        long total = jdbc.sql("SELECT coalesce(sum(amount), 0) FROM entries").query(Long.class).single();
        List<UUID> mismatched = jdbc.sql("""
                        SELECT a.id FROM accounts a
                        LEFT JOIN entries e ON e.account_id = a.id
                        WHERE a.user_id IS NOT NULL
                        GROUP BY a.id, a.balance
                        HAVING a.balance <> coalesce(sum(e.amount), 0)
                        """)
                .query(UUID.class)
                .list();

        unbalancedAmount.set(total);
        mismatchedAccounts.set(mismatched.size());
        if (total != 0) {
            log.atError().addKeyValue("unbalanced_amount", total).log("Ledger entries do not sum to zero");
        }
        mismatched.stream().limit(MAX_REPORTED_ACCOUNTS).forEach(accountId -> log.atError()
                .addKeyValue("account_id", accountId)
                .log("Cached balance does not match entries"));
    }
}
