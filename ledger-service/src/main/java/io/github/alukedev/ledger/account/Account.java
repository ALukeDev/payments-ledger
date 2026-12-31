package io.github.alukedev.ledger.account;

import java.util.UUID;

public record Account(
        UUID id,
        AccountType type,
        String name,
        String sortCode,
        String accountNumber,
        String currency,
        long balance,
        long availableBalance,
        long overdraftLimit) {

    static Account withoutOverdraft(
            UUID id,
            AccountType type,
            String name,
            String sortCode,
            String accountNumber,
            String currency,
            long balance) {
        return new Account(id, type, name, sortCode, accountNumber, currency, balance, balance, 0);
    }
}
