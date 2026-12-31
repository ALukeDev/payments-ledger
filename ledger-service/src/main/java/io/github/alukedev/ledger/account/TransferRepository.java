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
        UUID transferId = jdbc.sql("""
                        INSERT INTO transfers
                            (type, from_account_id, to_account_id, amount, currency, payee_name, created_at)
                        VALUES (:type, :from, :to, :amount, :currency, :payeeName, :now)
                        RETURNING id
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
        jdbc.sql("""
                        INSERT INTO entries (transfer_id, account_id, amount, created_at)
                        VALUES (:transferId, :from, -:amount, :now), (:transferId, :to, :amount, :now)
                        """)
                .param("transferId", transferId)
                .param("from", fromAccountId)
                .param("to", toAccountId)
                .param("amount", amount)
                .param("now", utc(now))
                .update();
        return transferId;
    }
}
