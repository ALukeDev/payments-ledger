package io.github.alukedev.ledger.account;

import io.github.alukedev.ledger.security.CurrentSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
class AccountController {

    private static final String DEFAULT_NAME = "Current account";

    private final AccountService accounts;

    AccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping("/accounts")
    ResponseEntity<Account> open(
            @AuthenticationPrincipal CurrentSession session,
            @Valid @RequestBody OpenAccountRequest request,
            HttpServletRequest http) {
        Account account = accounts.open(session.userId(), AccountType.of(request.type()), request.nameOrDefault());
        return ResponseEntity.created(URI.create(http.getContextPath() + "/accounts/" + account.id())).body(account);
    }

    @GetMapping("/accounts")
    List<Account> list(@AuthenticationPrincipal CurrentSession session) {
        return accounts.list(session.userId());
    }

    @GetMapping("/accounts/{id}")
    Account get(@AuthenticationPrincipal CurrentSession session, @PathVariable UUID id) {
        return accounts.get(id, session.userId());
    }

    @GetMapping("/accounts/{id}/entries")
    EntryPage entries(
            @AuthenticationPrincipal CurrentSession session,
            @PathVariable UUID id,
            @RequestParam @Nullable UUID before,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        List<Entry> entries = accounts.entries(id, session.userId(), before, limit + 1);
        if (entries.size() <= limit) {
            return new EntryPage(entries, null);
        }
        List<Entry> page = entries.subList(0, limit);
        return new EntryPage(page, page.getLast().id());
    }

    record OpenAccountRequest(
            @NotNull @Pattern(regexp = "current") String type,
            @Nullable @Pattern(regexp = "(?s).*\\S.*") @Size(max = 50) String name) {

        String nameOrDefault() {
            return name == null ? DEFAULT_NAME : name.strip();
        }
    }

    record EntryPage(List<Entry> entries, @Nullable UUID nextBefore) {
    }
}
