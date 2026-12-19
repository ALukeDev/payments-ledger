package io.github.alukedev.ledger.transfer;

import io.github.alukedev.ledger.account.AccountNotFoundException;
import io.github.alukedev.ledger.account.AccountRepository;
import io.github.alukedev.ledger.account.LockedAccount;
import io.github.alukedev.ledger.account.TransferRepository;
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

    private final AccountRepository accounts;
    private final TransferRepository transfers;
    private final IdempotencyKeyRepository keys;
    private final TransactionOperations transactions;
    private final JsonMapper json;
    private final MeterRegistry meters;

    TransferService(
            AccountRepository accounts,
            TransferRepository transfers,
            IdempotencyKeyRepository keys,
            TransactionOperations transactions,
            JsonMapper json,
            MeterRegistry meters) {
        this.accounts = accounts;
        this.transfers = transfers;
        this.keys = keys;
        this.transactions = transactions;
        this.json = json;
        this.meters = meters;
    }

    StoredResponse send(UUID userId, String key, TransferRequest request) {
        if (request.fromAccountId().equals(request.toAccountId())) {
            throw TransferProblems.sameAccount();
        }
        byte[] requestHash = request.hash();
        return transactions.execute(transaction -> {
            if (!keys.claim(userId, key, requestHash, Instant.now())) {
                return replay(userId, key, requestHash);
            }
            StoredResponse response = transfer(userId, request);
            keys.saveResponse(userId, key, response);
            return response;
        });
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

    private StoredResponse transfer(UUID userId, TransferRequest request) {
        LockedAccount from = null;
        LockedAccount to = null;
        for (UUID id : lockOrder(request.fromAccountId(), request.toAccountId())) {
            LockedAccount locked = accounts.lockById(id).orElseThrow(AccountNotFoundException::new);
            if (id.equals(request.fromAccountId())) {
                from = locked;
            } else {
                to = locked;
            }
        }
        if (!from.isOwnedBy(userId) || !to.isCustomerAccount()) {
            throw new AccountNotFoundException();
        }
        if (from.balance() < request.amount()) {
            count("insufficient_funds");
            return new StoredResponse(HttpStatus.UNPROCESSABLE_CONTENT.value(),
                    json.writeValueAsString(TransferProblems.insufficientFunds()));
        }

        Instant now = Instant.now();
        UUID transferId = transfers.record("payment", from.id(), to.id(), request.amount(), request.currency(), now);
        accounts.addToBalance(from.id(), -request.amount());
        accounts.addToBalance(to.id(), request.amount());
        count("completed");
        log.atInfo()
                .addKeyValue("transfer_id", transferId)
                .addKeyValue("from_account_id", from.id())
                .addKeyValue("to_account_id", to.id())
                .log("Payment completed");
        Transfer transfer = new Transfer(transferId, from.id(), to.id(), request.amount(), request.currency(), now);
        return new StoredResponse(HttpStatus.CREATED.value(), json.writeValueAsString(transfer));
    }

    private static UUID[] lockOrder(UUID first, UUID second) {
        return first.compareTo(second) < 0 ? new UUID[] {first, second} : new UUID[] {second, first};
    }

    private void count(String outcome) {
        meters.counter("ledger.payments", "outcome", outcome).increment();
    }
}
