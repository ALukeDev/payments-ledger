package io.github.alukedev.ledger.account;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

record Entry(UUID id, UUID transferId, TransferType type, long amount, @Nullable String payeeName, Instant createdAt) {
}
