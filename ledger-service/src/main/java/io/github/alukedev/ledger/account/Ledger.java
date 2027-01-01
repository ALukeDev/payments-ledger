package io.github.alukedev.ledger.account;

import io.github.alukedev.ledger.outbox.Outbox;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class Ledger {

    private final AccountRepository accounts;
    private final TransferRepository transfers;
    private final Outbox outbox;

    Ledger(AccountRepository accounts, TransferRepository transfers, Outbox outbox) {
        this.accounts = accounts;
        this.transfers = transfers;
        this.outbox = outbox;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public LockedAccounts lock(UUID fromAccountId, UUID toAccountId) {
        boolean fromFirst = fromAccountId.compareTo(toAccountId) < 0;
        LockedAccount first = lockOrRead(fromFirst ? fromAccountId : toAccountId);
        LockedAccount second = lockOrRead(fromFirst ? toAccountId : fromAccountId);
        return fromFirst ? new LockedAccounts(first, second) : new LockedAccounts(second, first);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public PostedTransfer post(
            TransferType type, LockedAccounts locked, long amount, String currency, @Nullable String payeeName) {
        LockedAccount from = locked.from();
        LockedAccount to = locked.to();
        Instant now = Instant.now();
        UUID transferId = transfers.record(type, from.id(), to.id(), amount, currency, payeeName, now);
        if (from.isCustomerAccount()) {
            accounts.addToBalance(from.id(), -amount);
        }
        if (to.isCustomerAccount()) {
            accounts.addToBalance(to.id(), amount);
        }
        outbox.add(new TransferCompleted(transferId, type, from.id(), to.id(), amount, currency, now), now);
        return new PostedTransfer(transferId, now);
    }

    public boolean hasPaid(UUID userId, UUID toAccountId) {
        return transfers.hasPaid(userId, toAccountId);
    }

    public UUID systemAccount(AccountType type) {
        return accounts.systemAccount(type);
    }

    private LockedAccount lockOrRead(UUID accountId) {
        return accounts.lockCustomerAccount(accountId)
                .or(() -> accounts.findSystemAccount(accountId))
                .orElseThrow(AccountNotFoundException::new);
    }
}
