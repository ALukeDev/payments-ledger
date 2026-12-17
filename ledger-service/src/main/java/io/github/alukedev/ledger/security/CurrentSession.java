package io.github.alukedev.ledger.security;

import java.util.UUID;

public record CurrentSession(UUID userId, SecretToken token) {
}
