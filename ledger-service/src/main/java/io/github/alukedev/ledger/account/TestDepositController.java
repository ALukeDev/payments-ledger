package io.github.alukedev.ledger.account;

import io.github.alukedev.ledger.security.CurrentSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnBooleanProperty("ledger.test-deposits.enabled")
class TestDepositController {

    private final AccountService accounts;

    TestDepositController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping("/accounts/{id}/test-deposits")
    Account deposit(
            @AuthenticationPrincipal CurrentSession session,
            @PathVariable UUID id,
            @Valid @RequestBody TestDepositRequest request) {
        return accounts.deposit(id, session.userId(), request.amount());
    }

    record TestDepositRequest(@Min(1) @Max(1_000_000) long amount) {
    }
}
