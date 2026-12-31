package io.github.alukedev.ledger.outbox;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

record StoredEvent(UUID id, String eventType, UUID messageKey, String payload, @Nullable String traceParent) {
}
