package io.github.alukedev.ledger.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import io.github.alukedev.ledger.IntegrationTest;
import io.github.alukedev.ledger.SignedInUser;
import io.github.alukedev.ledger.user.UserRepository;
import java.io.UnsupportedEncodingException;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@IntegrationTest
class AccountTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private SignedInUser alice;
    private SignedInUser bob;

    @BeforeEach
    void signIn() {
        alice = SignedInUser.create(mvc, users, passwordEncoder);
        bob = SignedInUser.create(mvc, users, passwordEncoder);
    }

    @Test
    void opensEmptyAccount() {
        MvcTestResult response = alice.post("/accounts", "{\"type\": \"current\"}");

        assertThat(response).hasStatus(201);
        String id = idOf(response);
        assertThat(response).headers().hasValue("Location", "/accounts/" + id);
        assertThat(alice.get("/accounts/" + id)).hasStatusOk().bodyJson()
                .isLenientlyEqualTo("""
                        {"type": "current", "name": "Current account", "currency": "GBP",
                         "balance": 0, "availableBalance": 0, "overdraftLimit": 0}
                        """);
    }

    @Test
    void opensAccountWithChosenName() {
        MvcTestResult response = alice.post("/accounts", "{\"type\": \"current\", \"name\": \"  Holiday fund \"}");

        assertThat(response).hasStatus(201).bodyJson().extractingPath("$.name").isEqualTo("Holiday fund");
        assertThat(alice.get("/accounts")).bodyJson().extractingPath("$[*].name").isEqualTo(List.of("Holiday fund"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "123456789012345678901234567890123456789012345678901"})
    void rejectsInvalidName(String name) {
        assertThat(alice.post("/accounts", "{\"type\": \"current\", \"name\": \"%s\"}".formatted(name))).hasStatus(400);
        assertThat(alice.get("/accounts")).bodyJson().extractingPath("$").asArray().isEmpty();
    }

    @Test
    void listsOnlyOwnAccounts() {
        open(alice);
        open(alice);
        open(bob);

        assertThat(alice.get("/accounts")).hasStatusOk().bodyJson().extractingPath("$").asArray().hasSize(2);
    }

    @Test
    void otherUsersAccountLooksMissing() {
        String account = open(alice);

        assertThat(bob.get("/accounts/" + account)).hasStatus(404);
        assertThat(bob.get("/accounts/" + account + "/entries")).hasStatus(404);
        assertThat(deposit(bob, account, 100)).hasStatus(404);
        assertThat(balance(alice, account)).isZero();
    }

    @Test
    void depositAddsBalanceAndHistory() {
        String account = open(alice);

        assertThat(deposit(alice, account, 10_000)).hasStatusOk().bodyJson()
                .isLenientlyEqualTo("{\"balance\": 10000, \"availableBalance\": 10000, \"overdraftLimit\": 0}");

        assertThat(alice.get("/accounts/" + account + "/entries")).hasStatusOk().bodyJson()
                .isLenientlyEqualTo("{\"entries\": [{\"type\": \"test_deposit\", \"amount\": 10000}], \"nextBefore\": null}");
    }

    @Test
    void historyIsPagedNewestFirst() {
        String account = open(alice);
        deposit(alice, account, 1);
        deposit(alice, account, 2);
        deposit(alice, account, 3);

        MvcTestResult first = alice.get("/accounts/" + account + "/entries?limit=2");
        assertThat(first).bodyJson().extractingPath("$.entries[*].amount").isEqualTo(List.of(3, 2));
        String next = read(first, "$.nextBefore");

        assertThat(alice.get("/accounts/" + account + "/entries?limit=2&before=" + next)).bodyJson()
                .isLenientlyEqualTo("{\"entries\": [{\"amount\": 1}], \"nextBefore\": null}");
    }

    @Test
    void simultaneousDepositsAreAllCounted() throws Exception {
        String account = open(alice);
        List<Callable<MvcTestResult>> deposits = IntStream.rangeClosed(1, 20)
                .<Callable<MvcTestResult>>mapToObj(amount -> () -> deposit(alice, account, amount))
                .toList();

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (var response : executor.invokeAll(deposits)) {
                assertThat(response.get()).hasStatusOk();
            }
        }

        assertThat(balance(alice, account)).isEqualTo(210);
        assertThat(alice.get("/accounts/" + account + "/entries")).bodyJson()
                .extractingPath("$.entries").asArray().hasSize(20);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -100, 1_000_001})
    void rejectsInvalidDepositAmount(long amount) {
        String account = open(alice);

        assertThat(deposit(alice, account, amount)).hasStatus(400);
        assertThat(balance(alice, account)).isZero();
    }

    @Test
    void rejectsUnsupportedAccountType() {
        assertThat(alice.post("/accounts", "{\"type\": \"savings\"}")).hasStatus(400);
    }

    @Test
    void changesNeedCsrfToken() {
        assertThat(alice.postWithoutCsrfToken("/accounts", "{\"type\": \"current\"}")).hasStatus(403);
    }

    private String open(SignedInUser user) {
        return idOf(user.post("/accounts", "{\"type\": \"current\"}"));
    }

    private static MvcTestResult deposit(SignedInUser user, String account, long amount) {
        return user.post("/accounts/" + account + "/test-deposits", "{\"amount\": %d}".formatted(amount));
    }

    private static long balance(SignedInUser user, String account) {
        return ((Number) read(user.get("/accounts/" + account), "$.balance")).longValue();
    }

    private static String idOf(MvcTestResult response) {
        return read(response, "$.id");
    }

    private static <T> T read(MvcTestResult response, String path) {
        try {
            return JsonPath.read(response.getResponse().getContentAsString(), path);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
