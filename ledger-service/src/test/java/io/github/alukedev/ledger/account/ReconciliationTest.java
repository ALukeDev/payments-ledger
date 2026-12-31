package io.github.alukedev.ledger.account;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.alukedev.ledger.IntegrationTest;
import io.github.alukedev.ledger.user.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

@IntegrationTest
class ReconciliationTest {

    @Autowired
    private Reconciliation reconciliation;

    @Autowired
    private ReconciliationRepository repository;

    @Autowired
    private AccountService accounts;

    @Autowired
    private UserRepository users;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private TransactionOperations transactions;

    @Autowired
    private MeterRegistry meters;

    private UUID userId;
    private UUID account;

    @BeforeEach
    void openFundedAccount() {
        userId = users.createUnlessRegistered(UUID.randomUUID() + "@example.com", "Alice", "hash", Instant.now())
                .orElseThrow();
        account = accounts.open(userId, AccountType.CURRENT, "Current account").id();
        accounts.deposit(account, userId, 10_000);
    }

    @AfterEach
    void startAgainFromTheFirstEntry() {
        jdbc.sql("TRUNCATE reconciliation_checkpoints").update();
        jdbc.sql("UPDATE reconciliation_boundary SET entry_id = '00000000-0000-0000-0000-000000000000'").update();
    }

    @Test
    void addsRecentEntriesToTheCheckpoint() {
        checkpointEverythingSoFar();
        accounts.deposit(account, userId, 500);

        assertThat(checkpoint()).isEqualTo(10_000);
        assertThat(mismatchedAfterRun()).isZero();
        assertThat(gauge("unbalanced.amount")).isZero();
    }

    @Test
    void checkpointsAddUpOverSeveralMoves() {
        checkpointEverythingSoFar();
        accounts.deposit(account, userId, 500);
        checkpointEverythingSoFar();

        assertThat(checkpoint()).isEqualTo(10_500);
        assertThat(mismatchedAfterRun()).isZero();
    }

    @Test
    void findsWrongBalanceOfAccountWithNoRecentEntries() {
        checkpointEverythingSoFar();
        addToBalance(1);
        try {
            assertThat(mismatchedAfterRun()).isEqualTo(1);
        } finally {
            addToBalance(-1);
        }
    }

    @Test
    void transferThatCommitsLateIsNotMissed() throws Exception {
        CountDownLatch written = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> slow = executor.submit(() -> transactions.executeWithoutResult(transaction -> {
                accounts.deposit(account, userId, 500);
                written.countDown();
                awaitQuietly(commit);
            }));
            written.await();
            try {
                Thread.sleep(5);
                reconciliation.run();
            } finally {
                commit.countDown();
            }
            slow.get();
        }

        assertThat(mismatchedAfterRun()).isZero();
    }

    @Test
    void instancesDoNotCountEntriesTwice() throws Exception {
        List<Future<?>> moves = new ArrayList<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 20; i++) {
                moves.add(executor.submit(this::checkpointEverythingSoFar));
            }
        }
        for (Future<?> move : moves) {
            move.get();
        }

        assertThat(checkpoint()).isEqualTo(10_000);
        assertThat(mismatchedAfterRun()).isZero();
    }

    @Test
    void checkpointDoesNotWaitForPayments() {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            transactions.executeWithoutResult(transaction -> {
                jdbc.sql("SELECT id FROM accounts WHERE id = :account FOR UPDATE")
                        .param("account", account).query(UUID.class).single();
                Future<?> move = executor.submit(this::checkpointEverythingSoFar);
                assertThat(move).succeedsWithin(Duration.ofSeconds(10));
            });
        }

        assertThat(checkpoint()).isEqualTo(10_000);
    }

    @Test
    void historyCheckFindsChangesToOldEntries() {
        checkpointEverythingSoFar();
        reconciliation.checkHistory();
        assertThat(gauge("changed.checkpoints")).isZero();

        changeOldEntries(1);
        try {
            assertThat(mismatchedAfterRun()).isZero();

            reconciliation.checkHistory();

            assertThat(gauge("changed.checkpoints")).isEqualTo(2);
        } finally {
            changeOldEntries(-1);
        }
    }

    private void checkpointEverythingSoFar() {
        try {
            Thread.sleep(5);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        transactions.executeWithoutResult(transaction -> repository.lockBoundary()
                .ifPresent(boundary -> repository.moveBoundary(boundary, Duration.ZERO)));
    }

    private double mismatchedAfterRun() {
        reconciliation.run();
        return gauge("mismatched.accounts");
    }

    private double gauge(String name) {
        return meters.get("ledger.reconciliation." + name).gauge().value();
    }

    private long checkpoint() {
        return jdbc.sql("SELECT balance FROM reconciliation_checkpoints WHERE account_id = :account")
                .param("account", account).query(Long.class).single();
    }

    private void addToBalance(long amount) {
        jdbc.sql("UPDATE accounts SET balance = balance + :amount WHERE id = :account")
                .param("amount", amount).param("account", account).update();
    }

    private void changeOldEntries(long change) {
        transactions.executeWithoutResult(transaction -> {
            jdbc.sql("SET LOCAL session_replication_role = replica").update();
            jdbc.sql("""
                            UPDATE entries SET amount = amount + sign(amount) * :change
                            WHERE transfer_id = (SELECT transfer_id FROM entries WHERE account_id = :account)
                            """)
                    .param("change", change).param("account", account).update();
        });
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
