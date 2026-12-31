package io.github.alukedev.ledger.outbox;

import java.util.UUID;

record StoredEvent(UUID id, String eventType, UUID messageKey, String payload) {
}
