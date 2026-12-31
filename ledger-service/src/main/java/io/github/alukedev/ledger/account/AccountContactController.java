package io.github.alukedev.ledger.account;

import io.github.alukedev.ledger.user.UserRepository;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AccountContactController {

    private final AccountRepository accounts;
    private final UserRepository users;

    AccountContactController(AccountRepository accounts, UserRepository users) {
        this.accounts = accounts;
        this.users = users;
    }

    @GetMapping("/internal/accounts/{id}/contact")
    Contact contact(@PathVariable UUID id) {
        return accounts.findOwner(id)
                .flatMap(users::findById)
                .map(user -> new Contact(user.email()))
                .orElseThrow(AccountNotFoundException::new);
    }

    record Contact(String email) {
    }
}
