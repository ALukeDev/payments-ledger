package io.github.alukedev.ledger.account;

import io.github.alukedev.ledger.user.User;
import io.github.alukedev.ledger.user.UserRepository;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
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
    ResponseEntity<Contact> contact(@PathVariable UUID id) {
        User owner = accounts.findOwner(id).flatMap(users::findById).orElseThrow(AccountNotFoundException::new);
        return users.isDemoUser(owner.id())
                ? ResponseEntity.noContent().build()
                : ResponseEntity.ok(new Contact(owner.email()));
    }

    record Contact(String email) {
    }
}
