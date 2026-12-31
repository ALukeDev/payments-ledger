package io.github.alukedev.notifications;

import java.time.Instant;
import java.util.UUID;

record TransferCompleted(
        UUID transferId, String transferType, UUID toAccountId, long amount, String currency, Instant completedAt) {
}
