package io.github.alukedev.ledger.account;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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

    private static final RowMapper<Account> ACCOUNT = (row, number) -> new Account(
            row.getObject("id", UUID.class),
            AccountType.of(row.getString("type")),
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
            row.getObject("created_at", OffsetDateTime.class).toInstant());

    private final JdbcClient jdbc;

    AccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Account open(UUID userId, AccountType type, Instant now) {
        return jdbc.sql("""
                        INSERT INTO accounts (user_id, type, currency, balance, created_at)
                        VALUES (:userId, :type, :currency, 0, :now)
                        RETURNING id, type, currency, balance
                        """)
                .param("userId", userId)
                .param("type", type.value())
                .param("currency", GBP)
                .param("now", utc(now))
                .query(ACCOUNT)
                .single();
    }

    List<Account> findAll(UUID userId) {
        return jdbc.sql("SELECT id, type, currency, balance FROM accounts WHERE user_id = :userId ORDER BY id")
                .param("userId", userId)
                .query(ACCOUNT)
                .list();
    }

    Optional<Account> find(UUID accountId, UUID userId) {
        return jdbc.sql("SELECT id, type, currency, balance FROM accounts WHERE id = :id AND user_id = :userId")
                .param("id", accountId)
                .param("userId", userId)
                .query(ACCOUNT)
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
                        SELECT e.id, e.transfer_id, t.type, e.amount, e.created_at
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

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
