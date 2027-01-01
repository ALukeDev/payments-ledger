package io.github.alukedev.ledger.account;

import io.github.alukedev.ledger.outbox.Outbox;
import java.time.Instant;
import java.util.List;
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
        List<LockedAccount> locked = accounts.lockCustomerAccounts(fromAccountId, toAccountId);
        return new LockedAccounts(lockedOrSystem(locked, fromAccountId), lockedOrSystem(locked, toAccountId));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public PostedTransfer post(
            TransferType type, LockedAccounts locked, long amount, String currency, @Nullable String payeeName) {
        LockedAccount from = locked.from();
        LockedAccount to = locked.to();
        Instant now = Instant.now();
        UUID transferId = transfers.record(type, from.id(), to.id(), amount, currency, payeeName, now);
        outbox.add(new TransferCompleted(transferId, type, from.id(), to.id(), amount, currency, now), now);
        return new PostedTransfer(transferId, now);
    }

    public boolean hasPaid(UUID userId, UUID toAccountId) {
        return transfers.hasPaid(userId, toAccountId);
    }

    public UUID systemAccount(AccountType type) {
        return accounts.systemAccount(type);
    }

    private LockedAccount lockedOrSystem(List<LockedAccount> locked, UUID accountId) {
        return locked.stream().filter(account -> account.id().equals(accountId)).findFirst()
                .or(() -> accounts.findSystemAccount(accountId))
                .orElseThrow(AccountNotFoundException::new);
    }
}
