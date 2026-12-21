package io.github.alukedev.ledger.passwordreset;

import io.github.alukedev.ledger.security.LinkRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class PasswordResetLinkRepository extends LinkRepository {

    PasswordResetLinkRepository(JdbcClient jdbc) {
        super(jdbc, Table.PASSWORD_RESET_LINKS);
    }
}
