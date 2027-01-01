package io.github.alukedev.ledger.account;

import static io.github.alukedev.ledger.database.Timestamps.utc;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class TransferRepository {

    private final JdbcClient jdbc;

    TransferRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    boolean hasPaid(UUID userId, UUID toAccountId) {
        return jdbc.sql("""
                        SELECT EXISTS (
                            SELECT 1 FROM accounts a
                            JOIN entries e ON e.account_id = a.id
                            JOIN transfers t ON t.id = e.transfer_id
                            WHERE a.user_id = :userId AND t.type = :type
                              AND t.from_account_id = a.id AND t.to_account_id = :to
                        )
                        """)
                .param("userId", userId)
                .param("type", TransferType.PAYMENT.value())
                .param("to", toAccountId)
                .query(Boolean.class)
                .single();
    }

    UUID record(
            TransferType type,
            UUID fromAccountId,
            UUID toAccountId,
            long amount,
            String currency,
            @Nullable String payeeName,
            Instant now) {
        return jdbc.sql("""
                        WITH transfer AS (
                            INSERT INTO transfers
                                (type, from_account_id, to_account_id, amount, currency, payee_name, created_at)
                            VALUES (:type, :from, :to, :amount, :currency, :payeeName, :now)
                            RETURNING id, from_account_id, to_account_id, amount, created_at
                        ), new_entries AS (
                            INSERT INTO entries (transfer_id, account_id, amount, created_at)
                            SELECT id, from_account_id, -amount, created_at FROM transfer
                            UNION ALL
                            SELECT id, to_account_id, amount, created_at FROM transfer
                            RETURNING account_id, amount
                        ), new_balances AS (
                            UPDATE accounts SET balance = balance + new_entries.amount
                            FROM new_entries
                            WHERE accounts.id = new_entries.account_id AND accounts.user_id IS NOT NULL
                        )
                        SELECT id FROM transfer
                        """)
                .param("type", type.value())
                .param("from", fromAccountId)
                .param("to", toAccountId)
                .param("amount", amount)
                .param("currency", currency)
                .param("payeeName", payeeName)
                .param("now", utc(now))
                .query(UUID.class)
                .single();
    }
}
