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
    private final Ledger ledger;
    private final TransactionOperations transactions;

    AccountService(AccountRepository accounts, Ledger ledger, TransactionOperations transactions) {
        this.accounts = accounts;
        this.ledger = ledger;
        this.transactions = transactions;
    }

    Account open(UUID userId, AccountType type) {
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
        return transactions.execute(transaction -> {
            LockedAccounts locked = ledger.lock(ledger.systemAccount(AccountType.TEST_FUNDING), accountId);
            LockedAccount account = locked.to();
            if (!account.isOwnedBy(userId)) {
                throw new AccountNotFoundException();
            }
            PostedTransfer transfer = ledger.post(TransferType.TEST_DEPOSIT, locked, amount, account.currency());
            log.atInfo().addKeyValue("account_id", accountId).addKeyValue("transfer_id", transfer.id())
                    .log("Test deposit");
            return new Account(account.id(), account.type(), account.currency(), account.balance() + amount);
        });
    }
}
