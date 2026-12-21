package io.github.alukedev.ledger.account;

import java.time.Instant;
import java.util.UUID;

public record PostedTransfer(UUID id, Instant createdAt) {
}
