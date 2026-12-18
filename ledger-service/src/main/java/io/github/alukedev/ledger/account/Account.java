package io.github.alukedev.ledger.account;

import java.util.UUID;

record Account(UUID id, String type, String currency, long balance) {
}
