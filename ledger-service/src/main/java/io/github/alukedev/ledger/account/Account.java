package io.github.alukedev.ledger.account;

import java.util.UUID;

public record Account(UUID id, AccountType type, String currency, long balance) {
}
