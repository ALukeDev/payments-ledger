package io.github.alukedev.ledger.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import io.github.alukedev.ledger.IntegrationTest;
import io.github.alukedev.ledger.LoginClient;
import io.github.alukedev.ledger.Mailbox;
import io.github.alukedev.ledger.user.UserRepository;
import jakarta.servlet.http.Cookie;
import java.io.UnsupportedEncodingException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@IntegrationTest
@TestPropertySource(properties = {
    "ledger.demo.enabled=true",
    "ledger.demo.max-users=40"
})
class DemoTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private UserRepository users;

    @Autowired
    private Mailbox mailbox;

    @Test
    void logsInNewUserWithSampleAccounts() {
        Visitor visitor = start();

        assertThat(visitor.get("/users/me")).bodyJson().isLenientlyEqualTo("{\"name\": \"Demo visitor\"}");
        assertThat(visitor.get("/accounts")).bodyJson().isLenientlyEqualTo("""
                [{"name": "Everyday", "balance": 197550}, {"name": "Savings", "balance": 50000}]
                """);
        assertThat(visitor.get("/accounts/" + visitor.account(0) + "/entries")).bodyJson().isLenientlyEqualTo("""
                {"entries": [
                    {"type": "payment", "amount": 1800, "payeeName": null},
                    {"type": "payment", "amount": -4250, "payeeName": "Wren Hartley"},
                    {"type": "payment", "amount": -50000, "payeeName": null},
                    {"type": "test_deposit", "amount": 250000}
                ]}
                """);
    }

    @Test
    void visitorsAreSeparateUsers() {
        Visitor one = start();
        Visitor other = start();

        assertThat(one.account(0)).isNotEqualTo(other.account(0));
        assertThat(one.get("/accounts/" + other.account(0))).hasStatus(404);
    }

    @Test
    void sessionCookieCannotBeReadByScripts() {
        Cookie session = LoginClient.session(begin(LoginClient.randomIpAddress()));

        assertThat(session.isHttpOnly()).isTrue();
        assertThat(session.getSecure()).isTrue();
        assertThat(session.getAttribute("SameSite")).isEqualTo("Strict");
    }

    @Test
    void siteNamesSomeoneWhoCanBePaid() {
        MvcTestResult site = mvc.get().uri("/site").exchange();
        assertThat(site).hasStatusOk();
        String payee = json(site, "$.demo.payee").toString();
        assertThat(payee).contains("Wren Hartley", "999999", "10203040");

        Visitor visitor = start();
        MvcTestResult check = visitor.post("/payees/check", """
                {"name": "Wren Hartley", "sortCode": "999999", "accountNumber": "10203040"}
                """);

        assertThat(check).bodyJson().isLenientlyEqualTo("{\"nameCheck\": \"match\"}");
        assertThat(visitor.pay(json(check, "$.accountId").toString())).hasStatus(201);
    }

    @Test
    void paysSomeoneNewWithoutPasswordTheyDoNotHave() {
        Visitor visitor = start();
        Visitor other = start();
        jdbc.sql("UPDATE sessions SET authenticated_at = now() - interval '1 hour'").update();

        assertThat(visitor.pay(other.account(0))).hasStatus(201);
    }

    @Test
    void enteringAnyPasswordIsRefused() {
        assertThat(start().post("/sessions/current/reauthentication", "{\"password\": \"anything at all\"}"))
                .hasStatus(422).bodyJson().isLenientlyEqualTo("{\"code\": \"password_incorrect\"}");
    }

    @Test
    void cannotLogInWithTheMadeUpAddress() {
        String email = json(start().get("/users/me"), "$.email").toString();

        assertThat(new LoginClient(mvc).logIn(email, "anything at all")).hasStatus(401)
                .bodyJson().isLenientlyEqualTo("{\"code\": \"login_failed\"}");
    }

    @Test
    void ownerHasNoAddressToEmail() {
        assertThat(mvc.get().uri("/internal/accounts/" + start().account(0) + "/contact")
                .header("Authorization", "Bearer test-service-token")
                .exchange()).hasStatus(204);
    }

    @Test
    void passwordResetSendsNothingToTheMadeUpAddress() {
        String demoEmail = json(start().get("/users/me"), "$.email").toString();
        String realEmail = UUID.randomUUID() + "@example.com";
        users.createUnlessRegistered(realEmail, "Alice", "hash", Instant.now());

        requestPasswordReset(demoEmail);
        requestPasswordReset(realEmail);

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(mailbox.messagesTo(realEmail)).hasSize(1));
        assertThat(mailbox.messagesTo(demoEmail)).isEmpty();
    }

    @Test
    void simultaneousVisitorsCannotExceedTheTotalLimit() throws Exception {
        start();
        fillUntilRoomFor(1);
        try {
            List<Future<MvcTestResult>> starts = new ArrayList<>();
            try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                for (int i = 0; i < 6; i++) {
                    starts.add(executor.submit(() -> begin(LoginClient.randomIpAddress())));
                }
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<MvcTestResult> start : starts) {
                statuses.add(start.get().getResponse().getStatus());
            }
            assertThat(statuses).containsExactlyInAnyOrder(204, 409, 409, 409, 409, 409);
        } finally {
            jdbc.sql("DELETE FROM users WHERE name = 'Filler'").update();
        }
    }

    @Test
    void stopsWhenTheDemoIsFull() {
        start();
        fillUntilRoomFor(0);
        try {
            MvcTestResult refused = begin(LoginClient.randomIpAddress());
            assertThat(LoginClient.session(refused)).isNull();
            assertThat(refused).hasStatus(409)
                    .bodyJson().isLenientlyEqualTo("{\"code\": \"demo_full\"}");
        } finally {
            jdbc.sql("DELETE FROM users WHERE name = 'Filler'").update();
        }
    }

    @Test
    void formFromAnotherSiteIsRefused() {
        MvcTestResult form =
                mvc.post().uri("/demo-users").contentType(MediaType.APPLICATION_FORM_URLENCODED).exchange();
        assertThat(form).hasStatus(415);
        assertThat(LoginClient.session(form)).isNull();
        assertThat(mvc.post().uri("/demo-users").exchange()).hasStatus(415);
    }

    @Test
    void signUpIsTurnedOff() {
        assertThat(mvc.post().uri("/registrations").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"someone@example.com\"}").exchange()).hasStatus(404);
    }

    @Test
    void oneAddressCannotStartManyDemos() {
        String ipAddress = LoginClient.randomIpAddress();
        for (int i = 0; i < 10; i++) {
            begin(ipAddress);
        }

        assertThat(begin(ipAddress)).hasStatus(429).containsHeader("Retry-After");
    }

    @Test
    void simultaneousVisitorsEachGetTheirOwnAccounts() throws Exception {
        List<Future<MvcTestResult>> starts = new ArrayList<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 5; i++) {
                starts.add(executor.submit(() -> begin(LoginClient.randomIpAddress())));
            }
        }
        for (Future<MvcTestResult> start : starts) {
            assertThat(start.get()).hasStatus(204);
        }
    }

    private void fillUntilRoomFor(int visitors) {
        jdbc.sql("""
                        INSERT INTO users (email, name, created_at, demo)
                        SELECT 'filler-' || n, 'Filler', now(), true
                        FROM generate_series(1, 40 - :visitors - (SELECT count(*) FROM users WHERE demo)) n
                        """).param("visitors", visitors).update();
    }

    private void requestPasswordReset(String email) {
        assertThat(mvc.post().uri("/password-resets").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\"}".formatted(email)).exchange()).hasStatus(202);
    }

    private Visitor start() {
        MvcTestResult response = begin(LoginClient.randomIpAddress());
        assertThat(response).hasStatus(204);
        return new Visitor(LoginClient.session(response), response.getResponse().getCookie("XSRF-TOKEN"));
    }

    private MvcTestResult begin(String ipAddress) {
        return mvc.post().uri("/demo-users")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .with(request -> {
                    request.setRemoteAddr(ipAddress);
                    return request;
                })
                .exchange();
    }

    private static Object json(MvcTestResult response, String path) {
        try {
            return JsonPath.read(response.getResponse().getContentAsString(), path);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private final class Visitor {

        private final Cookie session;
        private final Cookie csrf;

        private Visitor(Cookie session, Cookie csrf) {
            this.session = session;
            this.csrf = csrf;
        }

        MvcTestResult get(String path) {
            return mvc.get().uri(path).cookie(session).exchange();
        }

        MvcTestResult post(String path, String body) {
            return mvc.post().uri(path).cookie(session, csrf).header("X-XSRF-TOKEN", csrf.getValue())
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
        }

        String account(int index) {
            return json(get("/accounts"), "$[%d].id".formatted(index)).toString();
        }

        MvcTestResult pay(String to) {
            return post("/transfers", """
                    {"fromAccountId": "%s", "toAccountId": "%s", "amount": 100, "currency": "GBP"}
                    """.formatted(account(0), to));
        }
    }
}
