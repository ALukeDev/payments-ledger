package io.github.alukedev.ledger.transfer;

import java.time.Instant;
import java.util.UUID;

record Transfer(UUID id, UUID fromAccountId, UUID toAccountId, long amount, String currency, Instant createdAt) {
}
