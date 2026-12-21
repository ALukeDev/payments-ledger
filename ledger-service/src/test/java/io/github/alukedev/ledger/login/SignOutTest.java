package io.github.alukedev.ledger.login;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.alukedev.ledger.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;

@IntegrationTest
class SignOutTest {

    @Autowired
    private SignOut signOut;

    @Test
    void refusesToRunOutsideTransaction() {
        assertThatThrownBy(() -> signOut.everywhere(UUID.randomUUID()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }
}
