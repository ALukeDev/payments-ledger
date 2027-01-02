package io.github.alukedev.ledger.account;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class SampleAccounts {

    public static final String SORT_CODE = AccountRepository.SORT_CODE;

    private final AccountService accounts;
    private final AccountRepository repository;
    private final Ledger ledger;

    SampleAccounts(AccountService accounts, AccountRepository repository, Ledger ledger) {
        this.accounts = accounts;
        this.repository = repository;
        this.ledger = ledger;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void open(UUID userId, UUID payeeUserId, String payeeName, String payeeAccountNumber) {
        Account payee = openOnce(payeeUserId, payeeAccountNumber);
        Account everyday = accounts.open(userId, AccountType.CURRENT, "Everyday");
        Account savings = accounts.open(userId, AccountType.CURRENT, "Savings");

        post(TransferType.TEST_DEPOSIT, ledger.systemAccount(AccountType.TEST_FUNDING), everyday.id(), 250_000, null);
        post(TransferType.PAYMENT, everyday.id(), savings.id(), 50_000, null);
        post(TransferType.PAYMENT, everyday.id(), payee.id(), 4_250, payeeName);
        post(TransferType.PAYMENT, payee.id(), everyday.id(), 1_800, null);
    }

    private Account openOnce(UUID userId, String accountNumber) {
        return repository.openUnlessNumberTaken(
                        userId, AccountType.CURRENT, "Current account", accountNumber, Instant.now())
                .or(() -> repository.findAll(userId).stream().findFirst())
                .orElseThrow(() -> new IllegalStateException("The sample payee's number belongs to someone else"));
    }

    private void post(TransferType type, UUID from, UUID to, long amount, @Nullable String payeeName) {
        ledger.post(type, ledger.lock(from, to), amount, AccountRepository.GBP, payeeName);
    }
}
