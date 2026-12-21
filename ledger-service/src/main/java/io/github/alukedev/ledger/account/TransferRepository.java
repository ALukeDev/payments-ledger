package io.github.alukedev.ledger.account;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class TransferRepository {

    private final JdbcClient jdbc;

    TransferRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    UUID record(TransferType type, UUID fromAccountId, UUID toAccountId, long amount, String currency, Instant now) {
        UUID transferId = jdbc.sql("""
                        INSERT INTO transfers (type, from_account_id, to_account_id, amount, currency, created_at)
                        VALUES (:type, :from, :to, :amount, :currency, :now)
                        RETURNING id
                        """)
                .param("type", type.value())
                .param("from", fromAccountId)
                .param("to", toAccountId)
                .param("amount", amount)
                .param("currency", currency)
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

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
