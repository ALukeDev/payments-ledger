package io.github.alukedev.notifications;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "notifications")
class Notification {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    private UUID eventId;
    private UUID accountId;
    private UUID transferId;
    private long amount;
    private String currency;
    private Instant completedAt;
    private Instant createdAt;
    private @Nullable Instant sentAt;
    private @Nullable Instant nextAttemptAt;
    private int attempts;
    private @Nullable String traceParent;

    protected Notification() {
    }

    Notification(UUID eventId, TransferCompleted transfer, @Nullable String traceParent, Instant now) {
        this.eventId = eventId;
        this.accountId = transfer.toAccountId();
        this.transferId = transfer.transferId();
        this.amount = transfer.amount();
        this.currency = transfer.currency();
        this.completedAt = transfer.completedAt();
        this.traceParent = traceParent;
        this.createdAt = now;
        this.nextAttemptAt = now;
    }

    void startAttempt(Instant retryAt) {
        attempts++;
        nextAttemptAt = retryAt;
    }

    void markSent(Instant now) {
        sentAt = now;
        nextAttemptAt = null;
    }

    void giveUp() {
        nextAttemptAt = null;
    }

    UUID id() {
        return id;
    }

    UUID accountId() {
        return accountId;
    }

    UUID transferId() {
        return transferId;
    }

    long amount() {
        return amount;
    }

    String currency() {
        return currency;
    }

    Instant completedAt() {
        return completedAt;
    }

    Instant createdAt() {
        return createdAt;
    }

    @Nullable Instant sentAt() {
        return sentAt;
    }

    @Nullable Instant nextAttemptAt() {
        return nextAttemptAt;
    }

    @Nullable String traceParent() {
        return traceParent;
    }

    int attempts() {
        return attempts;
    }
}
