package io.github.alukedev.ledger.account;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ReconciliationRepository {

    private final JdbcClient jdbc;

    ReconciliationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    UUID boundary() {
        return jdbc.sql("SELECT entry_id FROM reconciliation_boundary").query(UUID.class).single();
    }

    Optional<UUID> lockBoundary() {
        return jdbc.sql("SELECT entry_id FROM reconciliation_boundary FOR UPDATE SKIP LOCKED")
                .query(UUID.class)
                .optional();
    }

    void moveBoundary(UUID from, Duration age) {
        UUID to = jdbc.sql("""
                        UPDATE reconciliation_boundary
                        SET entry_id = greatest(entry_id, uuidv7(make_interval(secs => -:seconds)))
                        RETURNING entry_id
                        """)
                .param("seconds", age.toSeconds())
                .query(UUID.class)
                .single();
        jdbc.sql("""
                        INSERT INTO reconciliation_checkpoints AS c (account_id, balance)
                        SELECT account_id, sum(amount) FROM entries
                        WHERE id > :from AND id <= :to
                        GROUP BY account_id
                        ON CONFLICT (account_id) DO UPDATE SET balance = c.balance + excluded.balance
                        """)
                .param("from", from)
                .param("to", to)
                .update();
    }

    long total(UUID boundary) {
        return jdbc.sql("""
                        SELECT (SELECT coalesce(sum(balance), 0) FROM reconciliation_checkpoints)
                             + (SELECT coalesce(sum(amount), 0) FROM entries
                                WHERE id > :boundary)
                        """)
                .param("boundary", boundary)
                .query(Long.class)
                .single();
    }

    List<UUID> accountsWithWrongBalance(UUID boundary) {
        return jdbc.sql("""
                        WITH recent AS (
                            SELECT account_id, sum(amount) AS amount FROM entries
                            WHERE id > :boundary
                            GROUP BY account_id
                        )
                        SELECT a.id FROM accounts a
                        LEFT JOIN reconciliation_checkpoints c ON c.account_id = a.id
                        LEFT JOIN recent r ON r.account_id = a.id
                        WHERE a.user_id IS NOT NULL
                          AND a.balance <> coalesce(c.balance, 0) + coalesce(r.amount, 0)
                        """)
                .param("boundary", boundary)
                .query(UUID.class)
                .list();
    }

    List<UUID> accountsWithWrongCheckpoint(UUID boundary) {
        return jdbc.sql("""
                        SELECT coalesce(c.account_id, e.account_id)
                        FROM reconciliation_checkpoints c
                        FULL JOIN (
                            SELECT account_id, sum(amount) AS balance FROM entries
                            WHERE id <= :boundary
                            GROUP BY account_id
                        ) e ON e.account_id = c.account_id
                        WHERE c.balance IS DISTINCT FROM e.balance
                        """)
                .param("boundary", boundary)
                .query(UUID.class)
                .list();
    }
}
