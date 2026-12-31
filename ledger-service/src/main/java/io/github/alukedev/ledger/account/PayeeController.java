package io.github.alukedev.ledger.account;

import com.fasterxml.jackson.annotation.JsonValue;
import io.github.alukedev.ledger.account.AccountRepository.OwnedAccount;
import io.github.alukedev.ledger.security.CurrentSession;
import io.github.alukedev.ledger.security.RateLimiter;
import io.github.alukedev.ledger.user.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PayeeController {

    private final AccountRepository accounts;
    private final UserRepository users;
    private final RateLimiter limiter;
    private final PayeeProperties properties;
    private final MeterRegistry meters;

    PayeeController(
            AccountRepository accounts,
            UserRepository users,
            RateLimiter limiter,
            PayeeProperties properties,
            MeterRegistry meters) {
        this.accounts = accounts;
        this.users = users;
        this.limiter = limiter;
        this.properties = properties;
        this.meters = meters;
    }

    @PostMapping("/payees/check")
    CheckedPayee check(@AuthenticationPrincipal CurrentSession session, @Valid @RequestBody PayeeRequest request) {
        limiter.check(
                "payee-check:" + session.userId(),
                properties.checksPerUser(),
                properties.checkWindow(),
                Instant.now());
        Optional<OwnedAccount> found = accounts.findByNumber(request.sortCode(), request.accountNumber());
        if (found.isEmpty()) {
            count("not_found");
            throw new AccountNotFoundException();
        }
        String owner = users.findById(found.get().userId()).orElseThrow().name();
        NameCheck result = PayeeName.matches(request.name(), owner) ? NameCheck.MATCH : NameCheck.NO_MATCH;
        count(result.value());
        return new CheckedPayee(found.get().id(), result);
    }

    private void count(String outcome) {
        meters.counter("ledger.payee.checks", "outcome", outcome).increment();
    }

    record PayeeRequest(
            @NotNull @Pattern(regexp = "[0-9]{6}") String sortCode,
            @NotNull @Pattern(regexp = "[0-9]{8}") String accountNumber,
            @NotBlank @Size(max = 100) String name) {
    }

    record CheckedPayee(UUID accountId, NameCheck nameCheck) {
    }

    enum NameCheck {
        MATCH("match"),
        NO_MATCH("no_match");

        private final String value;

        NameCheck(String value) {
            this.value = value;
        }

        @JsonValue
        String value() {
            return value;
        }
    }
}
