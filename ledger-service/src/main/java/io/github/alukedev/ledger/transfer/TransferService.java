package io.github.alukedev.ledger.transfer;

import io.github.alukedev.ledger.account.AccountNotFoundException;
import io.github.alukedev.ledger.account.Ledger;
import io.github.alukedev.ledger.account.LockedAccount;
import io.github.alukedev.ledger.account.LockedAccounts;
import io.github.alukedev.ledger.account.PostedTransfer;
import io.github.alukedev.ledger.account.TransferType;
import io.github.alukedev.ledger.login.StepUp;
import io.github.alukedev.ledger.security.CurrentSession;
import io.micrometer.core.instrument.MeterRegistry;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.databind.json.JsonMapper;

@Service
class TransferService {

    private static final Logger log = LoggerFactory.getLogger(TransferService.class);

    private final Ledger ledger;
    private final StepUp stepUp;
    private final IdempotencyKeyRepository keys;
    private final PaymentLimiter limiter;
    private final TransactionOperations transactions;
    private final JsonMapper json;
    private final MeterRegistry meters;

    TransferService(
            Ledger ledger,
            StepUp stepUp,
            IdempotencyKeyRepository keys,
            PaymentLimiter limiter,
            TransactionOperations transactions,
            JsonMapper json,
            MeterRegistry meters) {
        this.ledger = ledger;
        this.stepUp = stepUp;
        this.keys = keys;
        this.limiter = limiter;
        this.transactions = transactions;
        this.json = json;
        this.meters = meters;
    }

    StoredResponse send(CurrentSession session, String key, TransferRequest request) {
        UUID userId = session.userId();
        if (request.fromAccountId().equals(request.toAccountId())) {
            throw TransferProblems.sameAccount();
        }
        byte[] requestHash = request.hash();
        try {
            return limiter.run(request.fromAccountId(), request.toAccountId(),
                    () -> transactions.execute(transaction -> {
                        if (!keys.claim(userId, key, requestHash, Instant.now())) {
                            return replay(userId, key, requestHash);
                        }
                        StoredResponse response = transfer(session, request);
                        keys.saveResponse(userId, key, response);
                        return response;
                    }));
        } catch (AccountBusyException e) {
            count("account_busy");
            throw e;
        }
    }

    private StoredResponse replay(UUID userId, String key, byte[] requestHash) {
        IdempotencyKeyRepository.StoredKey stored = keys.find(userId, key).orElseThrow();
        if (!MessageDigest.isEqual(stored.requestHash(), requestHash)) {
            count("key_reused");
            throw TransferProblems.keyReused();
        }
        count("replayed");
        return stored.response();
    }

    private StoredResponse transfer(CurrentSession session, TransferRequest request) {
        UUID userId = session.userId();
        boolean hasPaidBefore = ledger.hasPaid(userId, request.toAccountId());
        LockedAccounts locked = ledger.lock(request.fromAccountId(), request.toAccountId());
        LockedAccount from = locked.from();
        LockedAccount to = locked.to();
        if (!from.isOwnedBy(userId) || !to.isCustomerAccount()) {
            throw new AccountNotFoundException();
        }
        if (from.balance() < request.amount()) {
            count("insufficient_funds");
            return new StoredResponse(HttpStatus.UNPROCESSABLE_CONTENT.value(),
                    json.writeValueAsString(TransferProblems.insufficientFunds()));
        }
        if (!to.isOwnedBy(userId) && !hasPaidBefore) {
            stepUp.requireRecentPassword(session);
        }

        PostedTransfer posted = ledger.post(
                TransferType.PAYMENT, locked, request.amount(), request.currency(), request.strippedPayeeName());
        count("completed");
        log.atInfo()
                .addKeyValue("transfer_id", posted.id())
                .addKeyValue("from_account_id", from.id())
                .addKeyValue("to_account_id", to.id())
                .log("Payment completed");
        Transfer transfer = new Transfer(
                posted.id(), from.id(), to.id(), request.amount(), request.currency(), posted.createdAt());
        return new StoredResponse(HttpStatus.CREATED.value(), json.writeValueAsString(transfer));
    }

    private void count(String outcome) {
        meters.counter("ledger.payments", "outcome", outcome).increment();
    }
}
