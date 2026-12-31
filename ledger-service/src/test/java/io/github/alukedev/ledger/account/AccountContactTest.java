package io.github.alukedev.ledger.account;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.alukedev.ledger.IntegrationTest;
import io.github.alukedev.ledger.SignedInUser;
import io.github.alukedev.ledger.user.UserRepository;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@IntegrationTest
class AccountContactTest {

    private static final String TOKEN = "Bearer test-service-token";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private AccountRepository accounts;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcClient jdbc;

    private String email;
    private UUID account;

    @BeforeEach
    void openAccount() {
        email = UUID.randomUUID() + "@example.com";
        UUID userId = users.createUnlessRegistered(email, "Alice", "hash", Instant.now()).orElseThrow();
        account = accounts.openUnlessNumberTaken(
                        userId, AccountType.CURRENT, "Current account", new AccountNumbers().next(), Instant.now())
                .orElseThrow().id();
    }

    @Test
    void serviceTokenReadsOwnersEmail() {
        assertThat(get("/internal/accounts/" + account + "/contact", TOKEN))
                .hasStatusOk().bodyJson().isStrictlyEqualTo("{\"email\": \"%s\"}".formatted(email));
    }

    @Test
    void requestWithoutTheRightTokenIsRefused() {
        String path = "/internal/accounts/" + account + "/contact";

        assertThat(mvc.get().uri(path)).hasStatus(401);
        assertThat(get(path, "Bearer wrong")).hasStatus(401);
        assertThat(get(path, "Bearer ")).hasStatus(401);
        assertThat(get(path, "test-service-token")).hasStatus(401);
    }

    @Test
    void userSessionDoesNotWorkOnInternalEndpoints() {
        SignedInUser user = SignedInUser.create(mvc, users, passwordEncoder);

        assertThat(user.get("/internal/accounts/" + account + "/contact")).hasStatus(401);
    }

    @Test
    void serviceTokenDoesNotWorkOnUserEndpoints() {
        assertThat(get("/accounts", TOKEN)).hasStatus(401);
        assertThat(get("/users/me", TOKEN)).hasStatus(401);
    }

    @Test
    void unknownAndSystemAccountsHaveNoContact() {
        UUID funding = jdbc.sql("SELECT id FROM accounts WHERE type = 'test_funding'").query(UUID.class).single();

        assertThat(get("/internal/accounts/" + UUID.randomUUID() + "/contact", TOKEN)).hasStatus(404);
        assertThat(get("/internal/accounts/" + funding + "/contact", TOKEN)).hasStatus(404);
    }

    private MvcTestResult get(String path, String authorization) {
        return mvc.get().uri(path).header("Authorization", authorization).exchange();
    }
}
