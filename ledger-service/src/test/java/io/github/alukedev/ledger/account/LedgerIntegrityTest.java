package io.github.alukedev.ledger.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.alukedev.ledger.ContainersTestConfiguration;
import io.github.alukedev.ledger.user.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.TransactionOperations;

@SpringBootTest
@Import(ContainersTestConfiguration.class)
class LedgerIntegrityTest {

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private TransactionOperations transactions;

    @Autowired
    private AccountService accounts;

    @Autowired
    private UserRepository users;

    @Autowired
    private Reconciliation reconciliation;

    @Autowired
    private MeterRegistry meters;

    private UUID userId;
    private UUID account;
    private UUID funding;

    @BeforeEach
    void openFundedAccount() {
        userId = users.createUnlessRegistered(UUID.randomUUID() + "@example.com", "Alice", "hash", Instant.now())
                .orElseThrow();
        account = accounts.open(userId, "current").id();
        accounts.deposit(account, userId, 10_000);
        funding = jdbc.sql("SELECT id FROM accounts WHERE type = 'test_funding'").query(UUID.class).single();
    }

    @Test
    void rejectsTransferWithOneEntry() {
        assertRejected(() -> {
            UUID transfer = insertTransfer(500);
            insertEntry(transfer, account, 500);
        });
    }

    @Test
    void rejectsEntriesThatBalanceButDoNotMatchTransfer() {
        assertRejected(() -> {
            UUID transfer = insertTransfer(500);
            insertEntry(transfer, funding, -400);
            insertEntry(transfer, account, 400);
        });
    }

    @Test
    void rejectsTransferWithoutEntries() {
        assertRejected(() -> insertTransfer(500));
    }

    @Test
    void acceptsBalancedTransfer() {
        transactions.executeWithoutResult(transaction -> {
            UUID transfer = insertTransfer(500);
            insertEntry(transfer, funding, -500);
            insertEntry(transfer, account, 500);
            setBalance(10_500);
        });
    }

    @Test
    void entriesCannotBeChangedOrDeleted() {
        assertThatThrownBy(() -> jdbc.sql("UPDATE entries SET amount = amount * 2 WHERE account_id = :account")
                .param("account", account).update())
                .isInstanceOf(DataAccessException.class).hasMessageContaining("cannot be changed or deleted");
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM entries WHERE account_id = :account")
                .param("account", account).update())
                .isInstanceOf(DataAccessException.class).hasMessageContaining("cannot be changed or deleted");
        assertThatThrownBy(() -> jdbc.sql("TRUNCATE entries CASCADE").update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void customerBalanceCannotGoNegative() {
        assertThatThrownBy(() -> jdbc.sql("UPDATE accounts SET balance = -1 WHERE id = :account")
                .param("account", account).update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void reconciliationFindsNothingWrongInValidLedger() {
        reconciliation.run();

        assertThat(gauge("ledger.reconciliation.unbalanced.amount")).isZero();
        assertThat(gauge("ledger.reconciliation.mismatched.accounts")).isZero();
    }

    @Test
    void reconciliationFindsWrongCachedBalance() {
        setBalance(10_001);
        try {
            reconciliation.run();

            assertThat(gauge("ledger.reconciliation.mismatched.accounts")).isEqualTo(1);
        } finally {
            setBalance(10_000);
        }
    }

    @Test
    void reconciliationFindsEntriesThatDoNotSumToZero() {
        UUID transfer = UUID.randomUUID();
        withTriggersDisabled("""
                INSERT INTO transfers (id, type, from_account_id, to_account_id, amount, currency, created_at)
                VALUES ('%1$s', 'test_deposit', '%2$s', '%3$s', 1, 'GBP', now());
                INSERT INTO entries (transfer_id, account_id, amount, created_at) VALUES ('%1$s', '%3$s', 1, now())
                """.formatted(transfer, funding, account));
        try {
            reconciliation.run();

            assertThat(gauge("ledger.reconciliation.unbalanced.amount")).isEqualTo(1);
        } finally {
            withTriggersDisabled("""
                    DELETE FROM entries WHERE transfer_id = '%1$s';
                    DELETE FROM transfers WHERE id = '%1$s'
                    """.formatted(transfer));
        }
    }

    private void assertRejected(Runnable writes) {
        assertThatThrownBy(() -> transactions.executeWithoutResult(transaction -> writes.run()))
                .isInstanceOf(TransactionSystemException.class)
                .rootCause().hasMessageContaining("must have one debit and one credit");
    }

    private UUID insertTransfer(long amount) {
        return jdbc.sql("""
                        INSERT INTO transfers (type, from_account_id, to_account_id, amount, currency, created_at)
                        VALUES ('test_deposit', :from, :to, :amount, 'GBP', now())
                        RETURNING id
                        """)
                .param("from", funding).param("to", account).param("amount", amount)
                .query(UUID.class).single();
    }

    private void insertEntry(UUID transfer, UUID entryAccount, long amount) {
        jdbc.sql("INSERT INTO entries (transfer_id, account_id, amount, created_at) VALUES (:t, :a, :amount, now())")
                .param("t", transfer).param("a", entryAccount).param("amount", amount).update();
    }

    private void setBalance(long balance) {
        jdbc.sql("UPDATE accounts SET balance = :balance WHERE id = :account")
                .param("balance", balance).param("account", account).update();
    }

    private void withTriggersDisabled(String statements) {
        transactions.executeWithoutResult(transaction -> {
            jdbc.sql("SET LOCAL session_replication_role = replica").update();
            for (String statement : statements.split(";")) {
                jdbc.sql(statement).update();
            }
        });
    }

    private double gauge(String name) {
        return meters.get(name).gauge().value();
    }
}
