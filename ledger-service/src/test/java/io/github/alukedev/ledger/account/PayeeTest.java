package io.github.alukedev.ledger.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import io.github.alukedev.ledger.IntegrationTest;
import io.github.alukedev.ledger.SignedInUser;
import io.github.alukedev.ledger.user.UserRepository;
import java.time.Instant;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionOperations;

@IntegrationTest
class PayeeTest {

    private static final String OWNER = "Test user";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AccountRepository accounts;

    @Autowired
    private Ledger ledger;

    @Autowired
    private TransactionOperations transactions;

    private SignedInUser alice;
    private String accountId;
    private String sortCode;
    private String accountNumber;

    @BeforeEach
    void openAccount() throws Exception {
        alice = SignedInUser.create(mvc, users, passwordEncoder);
        SignedInUser bob = SignedInUser.create(mvc, users, passwordEncoder);
        String account = bob.post("/accounts", "{\"type\": \"current\"}").getResponse().getContentAsString();
        accountId = JsonPath.read(account, "$.id");
        sortCode = JsonPath.read(account, "$.sortCode");
        accountNumber = JsonPath.read(account, "$.accountNumber");
    }

    @Test
    void accountsAreGivenNumbers() {
        assertThat(sortCode).isEqualTo("999999");
        assertThat(accountNumber).matches("[0-9]{8}");
    }

    @Test
    void findsAccountWhenNameMatches() {
        assertThat(check(sortCode, accountNumber, "test USER")).hasStatusOk().bodyJson()
                .isStrictlyEqualTo("{\"accountId\": \"%s\", \"nameCheck\": \"match\"}".formatted(accountId));
    }

    @Test
    void wrongNameDoesNotRevealRealOne() throws Exception {
        MvcTestResult response = check(sortCode, accountNumber, "Someone Else");

        assertThat(response).hasStatusOk().bodyJson()
                .isStrictlyEqualTo("{\"accountId\": \"%s\", \"nameCheck\": \"no_match\"}".formatted(accountId));
        assertThat(response.getResponse().getContentAsString()).doesNotContain(OWNER);
    }

    @Test
    void unknownNumbersAreNotFound() {
        String otherNumber = accountNumber.equals("00000000") ? "00000001" : "00000000";

        assertThat(check(sortCode, otherNumber, OWNER)).hasStatus(404)
                .bodyJson().extractingPath("$.code").isEqualTo("account_not_found");
        assertThat(check("111111", accountNumber, OWNER)).hasStatus(404);
    }

    @ParameterizedTest
    @CsvSource({"99-99-99, 12345678, A", "999999, 1234567, A", "999999, 123456789, A", "999999, 1234567x, A", "999999, 12345678, ' '"})
    void rejectsInvalidRequests(String sort, String number, String name) {
        assertThat(check(sort, number, name)).hasStatus(400);
    }

    @Test
    void checksAreLimitedForEachUser() {
        for (int i = 0; i < 20; i++) {
            assertThat(check(sortCode, accountNumber, "Guess " + i)).hasStatusOk();
        }

        assertThat(check(sortCode, accountNumber, OWNER)).hasStatus(429);
        SignedInUser carol = SignedInUser.create(mvc, users, passwordEncoder);
        assertThat(carol.post("/payees/check", body(sortCode, accountNumber, OWNER))).hasStatusOk();
    }

    @Test
    void numberAlreadyInUseIsNotGivenAgain() {
        UUID owner = users.createUnlessRegistered(UUID.randomUUID() + "@example.com", OWNER, "hash", Instant.now())
                .orElseThrow();
        String free = new AccountNumbers().next();
        Iterator<String> next = List.of(accountNumber, accountNumber, free).iterator();
        AccountNumbers numbers = new AccountNumbers() {
            @Override
            String next() {
                return next.next();
            }
        };

        Account opened = new AccountService(accounts, numbers, ledger, transactions)
                .open(owner, AccountType.CURRENT, "Bills");

        assertThat(opened.accountNumber()).isEqualTo(free);
        assertThat(accounts.findAll(owner)).hasSize(1);
    }

    private MvcTestResult check(String sort, String number, String name) {
        return alice.post("/payees/check", body(sort, number, name));
    }

    private static String body(String sort, String number, String name) {
        return """
                {"sortCode": "%s", "accountNumber": "%s", "name": "%s"}
                """.formatted(sort, number, name);
    }
}
