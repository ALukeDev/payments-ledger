package io.github.alukedev.ledger.account;

import static io.github.alukedev.ledger.database.Timestamps.utc;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class AccountRepository {

    private static final String GBP = "GBP";
    private static final String SORT_CODE = "999999";
    private static final String ACCOUNT_COLUMNS =
            "id, type, name, sort_code, account_number, currency, balance";

    private static final RowMapper<Account> ACCOUNT = (row, number) -> Account.withoutOverdraft(
            row.getObject("id", UUID.class),
            AccountType.of(row.getString("type")),
            row.getString("name"),
            row.getString("sort_code"),
            row.getString("account_number"),
            row.getString("currency"),
            row.getLong("balance"));

    private static final RowMapper<LockedAccount> LOCKED_ACCOUNT = (row, number) -> new LockedAccount(
            row.getObject("id", UUID.class),
            AccountType.of(row.getString("type")),
            row.getObject("user_id", UUID.class),
            row.getString("currency"),
            row.getObject("balance", Long.class));

    private static final RowMapper<Entry> ENTRY = (row, number) -> new Entry(
            row.getObject("id", UUID.class),
            row.getObject("transfer_id", UUID.class),
            TransferType.of(row.getString("type")),
            row.getLong("amount"),
            row.getString("payee_name"),
            row.getObject("created_at", OffsetDateTime.class).toInstant());

    private final JdbcClient jdbc;

    AccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<Account> openUnlessNumberTaken(
            UUID userId, AccountType type, String name, String accountNumber, Instant now) {
        return jdbc.sql("""
                        INSERT INTO accounts
                            (user_id, type, name, sort_code, account_number, currency, balance, created_at)
                        VALUES (:userId, :type, :name, :sortCode, :accountNumber, :currency, 0, :now)
                        ON CONFLICT (sort_code, account_number) DO NOTHING
                        RETURNING\s""" + ACCOUNT_COLUMNS)
                .param("userId", userId)
                .param("type", type.value())
                .param("name", name)
                .param("sortCode", SORT_CODE)
                .param("accountNumber", accountNumber)
                .param("currency", GBP)
                .param("now", utc(now))
                .query(ACCOUNT)
                .optional();
    }

    Optional<OwnedAccount> findByNumber(String sortCode, String accountNumber) {
        return jdbc.sql("""
                        SELECT id, user_id FROM accounts
                        WHERE sort_code = :sortCode AND account_number = :accountNumber
                        """)
                .param("sortCode", sortCode)
                .param("accountNumber", accountNumber)
                .query(OwnedAccount.class)
                .optional();
    }

    record OwnedAccount(UUID id, UUID userId) {
    }

    List<Account> findAll(UUID userId) {
        return jdbc.sql("SELECT " + ACCOUNT_COLUMNS + " FROM accounts WHERE user_id = :userId ORDER BY id")
                .param("userId", userId)
                .query(ACCOUNT)
                .list();
    }

    Optional<Account> find(UUID accountId, UUID userId) {
        return jdbc.sql("SELECT " + ACCOUNT_COLUMNS + " FROM accounts WHERE id = :id AND user_id = :userId")
                .param("id", accountId)
                .param("userId", userId)
                .query(ACCOUNT)
                .optional();
    }

    Optional<UUID> findOwner(UUID accountId) {
        return jdbc.sql("SELECT user_id FROM accounts WHERE id = :id AND user_id IS NOT NULL")
                .param("id", accountId)
                .query(UUID.class)
                .optional();
    }

    Optional<LockedAccount> lockCustomerAccount(UUID accountId) {
        return jdbc.sql("""
                        SELECT id, type, user_id, currency, balance FROM accounts
                        WHERE id = :id AND user_id IS NOT NULL
                        FOR UPDATE
                        """)
                .param("id", accountId)
                .query(LOCKED_ACCOUNT)
                .optional();
    }

    Optional<LockedAccount> findSystemAccount(UUID accountId) {
        return jdbc.sql("SELECT id, type, user_id, currency, balance FROM accounts WHERE id = :id AND user_id IS NULL")
                .param("id", accountId)
                .query(LOCKED_ACCOUNT)
                .optional();
    }

    UUID systemAccount(AccountType type) {
        return jdbc.sql("SELECT id FROM accounts WHERE type = :type AND user_id IS NULL")
                .param("type", type.value())
                .query(UUID.class)
                .single();
    }

    void addToBalance(UUID accountId, long amount) {
        jdbc.sql("UPDATE accounts SET balance = balance + :amount WHERE id = :id")
                .param("amount", amount)
                .param("id", accountId)
                .update();
    }

    List<Entry> entries(UUID accountId, @Nullable UUID before, int limit) {
        return jdbc.sql("""
                        SELECT e.id, e.transfer_id, t.type, e.amount, e.created_at,
                               CASE WHEN t.from_account_id = e.account_id THEN t.payee_name END AS payee_name
                        FROM entries e
                        JOIN transfers t ON t.id = e.transfer_id
                        WHERE e.account_id = :accountId AND (CAST(:before AS uuid) IS NULL OR e.id < :before)
                        ORDER BY e.id DESC
                        LIMIT :limit
                        """)
                .param("accountId", accountId)
                .param("before", before)
                .param("limit", limit)
                .query(ENTRY)
                .list();
    }
}
