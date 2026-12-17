package io.github.alukedev.ledger.user;

import java.util.UUID;

public record User(UUID id, String email, String name) {
}
