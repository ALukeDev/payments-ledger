package io.github.alukedev.ledger.account;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.alukedev.ledger.ContainersTestConfiguration;
import io.github.alukedev.ledger.SignedInUser;
import io.github.alukedev.ledger.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest(properties = "ledger.test-deposits.enabled=false")
@AutoConfigureMockMvc
@Import(ContainersTestConfiguration.class)
class TestDepositsDisabledTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void depositEndpointDoesNotExist() {
        SignedInUser alice = SignedInUser.create(mvc, users, passwordEncoder);
        String account = alice.post("/accounts", "{\"type\": \"current\"}").getResponse().getHeader("Location");

        assertThat(alice.post(account + "/test-deposits", "{\"amount\": 100}")).hasStatus(404);
    }
}
