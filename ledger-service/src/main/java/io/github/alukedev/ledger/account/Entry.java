package io.github.alukedev.ledger.account;

import java.time.Instant;
import java.util.UUID;

record Entry(UUID id, UUID transferId, TransferType type, long amount, Instant createdAt) {
}
