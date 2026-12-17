package io.github.alukedev.ledger.user;

import java.util.UUID;

public record StoredPassword(UUID userId, String hash) {
}
