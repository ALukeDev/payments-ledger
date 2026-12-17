package io.github.alukedev.ledger.user;

import io.github.alukedev.ledger.security.CurrentSession;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class UserController {

    private final UserRepository users;

    UserController(UserRepository users) {
        this.users = users;
    }

    @GetMapping("/users/me")
    User me(@AuthenticationPrincipal CurrentSession session) {
        return users.findById(session.userId()).orElseThrow();
    }
}
