package io.github.alukedev.ledger.account;

import java.security.SecureRandom;
import org.springframework.stereotype.Component;

@Component
class AccountNumbers {

    private final SecureRandom random = new SecureRandom();

    String next() {
        return "%08d".formatted(random.nextInt(100_000_000));
    }
}
