package io.github.alukedev.ledger.account;

import java.util.UUID;

public record Account(UUID id, String type, String currency, long balance) {
}
