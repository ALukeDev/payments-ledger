package io.github.alukedev.ledger.account;

import io.github.alukedev.ledger.outbox.Event;
import java.time.Instant;
import java.util.UUID;

record TransferCompleted(
        UUID transferId,
        TransferType transferType,
        UUID fromAccountId,
        UUID toAccountId,
        long amount,
        String currency,
        Instant completedAt) implements Event {

    @Override
    public String eventType() {
        return "transfer.completed";
    }

    @Override
    public UUID messageKey() {
        return transferId;
    }
}
