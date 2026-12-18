package io.github.alukedev.ledger.account;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

@Service
class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);

    private final AccountRepository accounts;
    private final TransferRepository transfers;
    private final TransactionOperations transactions;

    AccountService(AccountRepository accounts, TransferRepository transfers, TransactionOperations transactions) {
        this.accounts = accounts;
        this.transfers = transfers;
        this.transactions = transactions;
    }

    Account open(UUID userId, String type) {
        Account account = accounts.open(userId, type, Instant.now());
        log.atInfo().addKeyValue("user_id", userId).addKeyValue("account_id", account.id()).log("Account opened");
        return account;
    }

    List<Account> list(UUID userId) {
        return accounts.findAll(userId);
    }

    Account get(UUID accountId, UUID userId) {
        return accounts.find(accountId, userId).orElseThrow(AccountNotFoundException::new);
    }

    List<Entry> entries(UUID accountId, UUID userId, @Nullable UUID before, int limit) {
        get(accountId, userId);
        return accounts.entries(accountId, before, limit);
    }

    Account deposit(UUID accountId, UUID userId, long amount) {
        Account account = transactions.execute(transaction -> {
            Account locked = accounts.lock(accountId, userId).orElseThrow(AccountNotFoundException::new);
            UUID transferId = transfers.record("test_deposit", accounts.systemAccount("test_funding"), accountId,
                    amount, locked.currency(), Instant.now());
            accounts.addToBalance(accountId, amount);
            log.atInfo().addKeyValue("account_id", accountId).addKeyValue("transfer_id", transferId)
                    .log("Test deposit");
            return new Account(locked.id(), locked.type(), locked.currency(), locked.balance() + amount);
        });
        return account;
    }
}
