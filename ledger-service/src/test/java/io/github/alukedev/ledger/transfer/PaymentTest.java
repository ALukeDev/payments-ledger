package io.github.alukedev.ledger.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import io.github.alukedev.ledger.IntegrationTest;
import io.github.alukedev.ledger.SignedInUser;
import io.github.alukedev.ledger.user.UserRepository;
import java.io.UnsupportedEncodingException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionOperations;

@IntegrationTest
class PaymentTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private TransactionOperations transactions;

    private SignedInUser alice;
    private SignedInUser bob;
    private String aliceAccount;
    private String bobAccount;

    @BeforeEach
    void openAccounts() {
        alice = SignedInUser.create(mvc, users, passwordEncoder);
        bob = SignedInUser.create(mvc, users, passwordEncoder);
        aliceAccount = open(alice);
        bobAccount = open(bob);
        deposit(alice, aliceAccount, 10_000);
    }

    @Test
    void movesMoneyBetweenUsers() {
        MvcTestResult response = pay(alice, newKey(), aliceAccount, bobAccount, 5_000);

        assertThat(response).hasStatus(201).bodyJson().isLenientlyEqualTo("""
                {"fromAccountId": "%s", "toAccountId": "%s", "amount": 5000, "currency": "GBP"}
                """.formatted(aliceAccount, bobAccount));
        assertThat(balance(alice, aliceAccount)).isEqualTo(5_000);
        assertThat(balance(bob, bobAccount)).isEqualTo(5_000);
        assertThat(bob.get("/accounts/" + bobAccount + "/entries")).bodyJson()
                .isLenientlyEqualTo("{\"entries\": [{\"type\": \"payment\", \"amount\": 5000}]}");
    }

    @Test
    void onlySenderSeesNameTheyGave() throws Exception {
        assertThat(payNamed(newKey(), "\"  Gran \"")).hasStatus(201);

        assertThat(alice.get("/accounts/" + aliceAccount + "/entries?limit=1")).bodyJson()
                .extractingPath("$.entries[0].payeeName").isEqualTo("Gran");
        MvcTestResult received = bob.get("/accounts/" + bobAccount + "/entries");
        assertThat(received).bodyJson().extractingPath("$.entries[0].payeeName").isNull();
        assertThat(received.getResponse().getContentAsString()).doesNotContain("Gran");
        assertThat(paymentEvents()).singleElement()
                .satisfies(event -> assertThat(event.payload()).doesNotContain("Gran"));
    }

    @Test
    void nameIsOptional() {
        assertThat(pay(alice, newKey(), aliceAccount, bobAccount, 1_000)).hasStatus(201);

        assertThat(alice.get("/accounts/" + aliceAccount + "/entries?limit=1")).bodyJson()
                .extractingPath("$.entries[0].payeeName").isNull();
    }

    @Test
    void rejectsInvalidName() {
        assertThat(payNamed(newKey(), "\" \"")).hasStatus(400);
        assertThat(payNamed(newKey(), "\"" + "a".repeat(101) + "\"")).hasStatus(400);
        assertThat(balance(alice, aliceAccount)).isEqualTo(10_000);
    }

    @Test
    void keyCannotBeReusedWithDifferentName() {
        String key = newKey();
        assertThat(payNamed(key, "\"Grace\"")).hasStatus(201);

        assertThat(payNamed(key, "\"Greta\"")).hasStatus(422)
                .bodyJson().extractingPath("$.code").isEqualTo("idempotency_key_reused");
        assertThat(payNamed(key, "\"Grace\"")).hasStatus(201);
        assertThat(balance(alice, aliceAccount)).isEqualTo(9_000);
    }

    @Test
    void retryReturnsOriginalResponseWithoutPayingAgain() throws Exception {
        String key = newKey();
        MvcTestResult first = pay(alice, key, aliceAccount, bobAccount, 1_000);
        MvcTestResult retry = pay(alice, key, aliceAccount, bobAccount, 1_000);

        assertThat(retry).hasStatus(201);
        assertThat(retry.getResponse().getContentAsString()).isEqualTo(first.getResponse().getContentAsString());
        assertThat(balance(alice, aliceAccount)).isEqualTo(9_000);
        assertThat(paymentEvents()).hasSize(1);
    }

    @Test
    void simultaneousRetriesPayOnce() throws Exception {
        String key = newKey();

        List<MvcTestResult> responses = simultaneously(10, i -> pay(alice, key, aliceAccount, bobAccount, 1_000));

        assertThat(responses).allSatisfy(response -> assertThat(response).hasStatus(201));
        assertThat(responses.stream().map(response -> read(response, "$.id")).distinct()).hasSize(1);
        assertThat(balance(alice, aliceAccount)).isEqualTo(9_000);
        assertThat(paymentEvents()).hasSize(1);
    }

    @Test
    void busyAccountDoesNotHoldUpOthers() throws Exception {
        String carolAccount = open(SignedInUser.create(mvc, users, passwordEncoder));
        List<String> keys = IntStream.range(0, 15).mapToObj(i -> newKey()).toList();
        List<Future<MvcTestResult>> toBob = new ArrayList<>();
        SignedInUser dave = SignedInUser.create(mvc, users, passwordEncoder);
        String daveAccount = open(dave);
        deposit(dave, daveAccount, 10_000);

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            transactions.executeWithoutResult(transaction -> {
                jdbc.sql("SELECT id FROM accounts WHERE id = :id::uuid FOR UPDATE").param("id", bobAccount)
                        .query(UUID.class).single();
                keys.forEach(key ->
                        toBob.add(executor.submit(() -> pay(alice, key, aliceAccount, bobAccount, 100))));
                await().pollInSameThread().during(Duration.ofSeconds(1)).until(() -> jdbc
                        .sql("SELECT count(*) FROM pg_locks WHERE NOT granted").query(Long.class).single() == 4);

                Future<MvcTestResult> other =
                        executor.submit(() -> pay(dave, newKey(), daveAccount, carolAccount, 100));
                assertThat(other).succeedsWithin(Duration.ofSeconds(3))
                        .satisfies(response -> assertThat(response).hasStatus(201));
                await().until(() -> toBob.stream().filter(Future::isDone).count() == 11);
            });
        }

        List<String> refused = new ArrayList<>();
        for (int i = 0; i < keys.size(); i++) {
            MvcTestResult response = toBob.get(i).get();
            if (response.getResponse().getStatus() != 201) {
                assertThat(response).hasStatus(503).hasHeader("Retry-After", "1")
                        .bodyJson().isLenientlyEqualTo("{\"code\": \"account_busy\"}");
                refused.add(keys.get(i));
            }
        }
        assertThat(refused).hasSize(11);
        assertThat(balance(bob, bobAccount)).isEqualTo(400);
        assertThat(pay(alice, refused.getFirst(), aliceAccount, bobAccount, 100)).hasStatus(201);
    }

    @Test
    void paymentWritesEventWithItsDetails() {
        MvcTestResult response = pay(alice, newKey(), aliceAccount, bobAccount, 5_000);

        String transferId = read(response, "$.id");
        assertThat(paymentEvents()).singleElement().satisfies(event -> {
            assertThat(event.eventType()).isEqualTo("transfer.completed");
            assertThat(event.messageKey()).hasToString(transferId);
            assertThat(event.publishedAt()).isNull();
            assertThat(JsonPath.<Map<String, Object>>read(event.payload(), "$")).isEqualTo(Map.of(
                    "transferId", transferId,
                    "transferType", "payment",
                    "fromAccountId", aliceAccount,
                    "toAccountId", bobAccount,
                    "amount", 5_000,
                    "currency", "GBP",
                    "completedAt", read(response, "$.createdAt")));
        });
    }

    @Test
    void declinedPaymentWritesNoEvent() {
        assertThat(pay(alice, newKey(), aliceAccount, bobAccount, 20_000)).hasStatus(422);

        assertThat(paymentEvents()).isEmpty();
    }

    @Test
    void paymentRollsBackWhenItsEventCannotBeSaved() {
        String key = newKey();
        jdbc.sql("ALTER TABLE outbox ADD CONSTRAINT refuse_test_event CHECK (payload->>'fromAccountId' <> '%s') NOT VALID"
                .formatted(aliceAccount)).update();
        try {
            assertThat(pay(alice, key, aliceAccount, bobAccount, 1_000)).hasFailed();
        } finally {
            jdbc.sql("ALTER TABLE outbox DROP CONSTRAINT refuse_test_event").update();
        }

        assertThat(balance(alice, aliceAccount)).isEqualTo(10_000);
        assertThat(balance(bob, bobAccount)).isZero();
        assertThat(bob.get("/accounts/" + bobAccount + "/entries")).bodyJson().extractingPath("$.entries").asArray()
                .isEmpty();
        assertThat(pay(alice, key, aliceAccount, bobAccount, 1_000)).hasStatus(201);
    }

    @Test
    void declinedPaymentIsRememberedForItsKey() {
        String key = newKey();
        assertThat(pay(alice, key, aliceAccount, bobAccount, 20_000))
                .hasStatus(422)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().extractingPath("$.code").isEqualTo("insufficient_funds");
        deposit(alice, aliceAccount, 10_000);

        assertThat(pay(alice, key, aliceAccount, bobAccount, 20_000)).hasStatus(422);
        assertThat(pay(alice, newKey(), aliceAccount, bobAccount, 20_000)).hasStatus(201);
    }

    @Test
    void keyCannotBeReusedForDifferentPayment() {
        String key = newKey();
        pay(alice, key, aliceAccount, bobAccount, 1_000);

        assertThat(pay(alice, key, aliceAccount, bobAccount, 2_000))
                .hasStatus(422)
                .bodyJson().extractingPath("$.code").isEqualTo("idempotency_key_reused");
        assertThat(balance(alice, aliceAccount)).isEqualTo(9_000);
    }

    @Test
    void keysBelongToEachUser() {
        String key = newKey();
        deposit(bob, bobAccount, 1_000);

        assertThat(pay(alice, key, aliceAccount, bobAccount, 1_000)).hasStatus(201);
        assertThat(pay(bob, key, bobAccount, aliceAccount, 500)).hasStatus(201);
    }

    @Test
    void rejectedRequestDoesNotUseUpKey() {
        String key = newKey();

        assertThat(pay(alice, key, aliceAccount, UUID.randomUUID().toString(), 1_000)).hasStatus(404);

        assertThat(pay(alice, key, aliceAccount, bobAccount, 1_000)).hasStatus(201);
    }

    @Test
    void cannotSendFromSomeoneElsesAccount() {
        assertThat(pay(bob, newKey(), aliceAccount, bobAccount, 1_000)).hasStatus(404);
        assertThat(balance(alice, aliceAccount)).isEqualTo(10_000);
    }

    @Test
    void cannotSendToSystemAccount() {
        String funding = jdbc.sql("SELECT id FROM accounts WHERE type = 'test_funding'").query(String.class).single();

        assertThat(pay(alice, newKey(), aliceAccount, funding, 1_000)).hasStatus(404);
    }

    @Test
    void rejectsInvalidRequests() {
        assertThat(pay(alice, newKey(), aliceAccount, aliceAccount, 1_000))
                .hasStatus(400).bodyJson().extractingPath("$.code").isEqualTo("same_account");
        assertThat(pay(alice, newKey(), aliceAccount, bobAccount, 0)).hasStatus(400);
        assertThat(alice.post("/transfers", body(aliceAccount, bobAccount, 1_000))).hasStatus(400);
        assertThat(balance(alice, aliceAccount)).isEqualTo(10_000);
    }

    @Test
    void payingSomeoneNewNeedsRecentPassword() {
        String key = newKey();
        ageLogin();

        assertThat(pay(alice, key, aliceAccount, bobAccount, 1_000))
                .hasStatus(403)
                .bodyJson().extractingPath("$.code").isEqualTo("reauthentication_required");
        assertThat(balance(alice, aliceAccount)).isEqualTo(10_000);

        SignedInUser confirmed = alice.enterPasswordAgain();
        assertThat(pay(confirmed, key, aliceAccount, bobAccount, 1_000)).hasStatus(201);
        assertThat(balance(confirmed, aliceAccount)).isEqualTo(9_000);
    }

    @Test
    void payingSomeoneAgainNeedsNoPassword() {
        pay(alice, newKey(), aliceAccount, bobAccount, 1_000);
        String secondAccount = open(alice);
        deposit(alice, secondAccount, 1_000);
        ageLogin();

        assertThat(pay(alice, newKey(), aliceAccount, bobAccount, 1_000)).hasStatus(201);
        assertThat(pay(alice, newKey(), secondAccount, bobAccount, 1_000)).hasStatus(201);
    }

    @Test
    void beingPaidBySomeoneDoesNotMakeThemKnown() {
        deposit(bob, bobAccount, 1_000);
        pay(bob, newKey(), bobAccount, aliceAccount, 1_000);
        ageLogin();

        assertThat(pay(alice, newKey(), aliceAccount, bobAccount, 1_000)).hasStatus(403);
    }

    @Test
    void movingMoneyBetweenOwnAccountsNeedsNoPassword() {
        String savings = open(alice);
        ageLogin();

        assertThat(pay(alice, newKey(), aliceAccount, savings, 1_000)).hasStatus(201);
    }

    @Test
    void repeatOfCompletedPaymentNeedsNoPassword() {
        String key = newKey();
        MvcTestResult first = pay(alice, key, aliceAccount, bobAccount, 1_000);
        ageLogin();

        MvcTestResult repeat = pay(alice, key, aliceAccount, bobAccount, 1_000);

        assertThat(repeat).hasStatus(201);
        assertThat(PaymentTest.<String>read(repeat, "$.id")).isEqualTo(read(first, "$.id"));
    }

    @Test
    void simultaneousPaymentsCannotOverspend() {
        SignedInUser carol = SignedInUser.create(mvc, users, passwordEncoder);
        String carolAccount = open(carol);

        List<MvcTestResult> responses = simultaneously(2, i ->
                pay(alice, newKey(), aliceAccount, i == 0 ? bobAccount : carolAccount, 10_000));

        assertThat(responses.stream().map(response -> response.getResponse().getStatus()))
                .containsExactlyInAnyOrder(201, 422);
        assertThat(balance(alice, aliceAccount)).isZero();
        assertThat(balance(bob, bobAccount) + balance(carol, carolAccount)).isEqualTo(10_000);
    }

    @Test
    void opposingPaymentsDoNotDeadlock() {
        deposit(bob, bobAccount, 10_000);

        List<MvcTestResult> responses = simultaneously(40, i -> i % 2 == 0
                ? pay(alice, newKey(), aliceAccount, bobAccount, 100)
                : pay(bob, newKey(), bobAccount, aliceAccount, 100));

        assertThat(responses).allSatisfy(response -> assertThat(response).hasStatus(201));
        assertThat(balance(alice, aliceAccount)).isEqualTo(10_000);
        assertThat(balance(bob, bobAccount)).isEqualTo(10_000);
    }

    private void ageLogin() {
        jdbc.sql("""
                        UPDATE sessions SET authenticated_at = authenticated_at - interval '6 minutes'
                        WHERE user_id = (SELECT user_id FROM accounts WHERE id = CAST(:account AS uuid))
                        """)
                .param("account", aliceAccount)
                .update();
    }

    private List<StoredEvent> paymentEvents() {
        return jdbc.sql("""
                        SELECT event_type, message_key, payload::text AS payload, published_at FROM outbox
                        WHERE payload->>'fromAccountId' = :account
                        """)
                .param("account", aliceAccount)
                .query(StoredEvent.class)
                .list();
    }

    private record StoredEvent(
            String eventType, UUID messageKey, String payload, @Nullable OffsetDateTime publishedAt) {
    }

    private interface Request {
        MvcTestResult send(int index);
    }

    private static List<MvcTestResult> simultaneously(int count, Request request) {
        List<Callable<MvcTestResult>> calls = IntStream.range(0, count)
                .<Callable<MvcTestResult>>mapToObj(i -> () -> request.send(i))
                .toList();
        List<MvcTestResult> results = new ArrayList<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (var future : executor.invokeAll(calls)) {
                results.add(future.resultNow());
            }
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        return results;
    }

    private MvcTestResult payNamed(String key, String name) {
        return alice.post("/transfers", """
                {"fromAccountId": "%s", "toAccountId": "%s", "amount": 1000, "currency": "GBP", "payeeName": %s}
                """.formatted(aliceAccount, bobAccount, name), "Idempotency-Key", key);
    }

    private static MvcTestResult pay(SignedInUser user, String key, String from, String to, long amount) {
        return user.post("/transfers", body(from, to, amount), "Idempotency-Key", key);
    }

    private static String body(String from, String to, long amount) {
        return """
                {"fromAccountId": "%s", "toAccountId": "%s", "amount": %d, "currency": "GBP"}
                """.formatted(from, to, amount);
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }

    private static String open(SignedInUser user) {
        return read(user.post("/accounts", "{\"type\": \"current\"}"), "$.id");
    }

    private static void deposit(SignedInUser user, String account, long amount) {
        assertThat(user.post("/accounts/" + account + "/test-deposits", "{\"amount\": %d}".formatted(amount)))
                .hasStatusOk();
    }

    private static long balance(SignedInUser user, String account) {
        return ((Number) read(user.get("/accounts/" + account), "$.balance")).longValue();
    }

    private static <T> T read(MvcTestResult response, String path) {
        try {
            return JsonPath.read(response.getResponse().getContentAsString(), path);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
