package io.github.alukedev.ledger.registration;

import io.github.alukedev.ledger.security.LinkRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class RegistrationLinkRepository extends LinkRepository {

    RegistrationLinkRepository(JdbcClient jdbc) {
        super(jdbc, Table.REGISTRATION_LINKS);
    }
}
