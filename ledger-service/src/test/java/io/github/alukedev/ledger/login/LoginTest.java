package io.github.alukedev.ledger.login;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.alukedev.ledger.IntegrationTest;
import io.github.alukedev.ledger.LoginClient;
import io.github.alukedev.ledger.security.SecretToken;
import io.github.alukedev.ledger.user.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@IntegrationTest
class LoginTest {

    private static final String PASSWORD = "seven quiet otters paint";
    private static final String WRONG_PASSWORD = "eight noisy badgers sing";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MeterRegistry meters;

    @Autowired
    private ExpiredLoginDataCleanup cleanup;

    private final String email = "alice-" + UUID.randomUUID() + "@example.com";
    private final String ipAddress = LoginClient.randomIpAddress();
    private LoginClient client;
    private UUID userId;

    @BeforeEach
    void createUser() {
        client = new LoginClient(mvc, ipAddress);
        userId = users.createUnlessRegistered(email, "Alice", passwordEncoder.encode(PASSWORD), Instant.now())
                .orElseThrow();
    }

    @Test
    void loginSetsProtectedCookieAndStoresOnlyItsHash() {
        MvcTestResult response = client.logIn(email.toUpperCase(), PASSWORD);

        assertThat(response).hasStatus(204);
        assertThat(response.getResponse().getHeaders("Set-Cookie"))
                .filteredOn(header -> header.startsWith("__Host-session="))
                .singleElement().asString()
                .contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/", "Max-Age=43200");
        byte[] stored = jdbc.sql("SELECT token_hash FROM sessions WHERE user_id = :userId")
                .param("userId", userId).query(byte[].class).single();
        assertThat(stored).isEqualTo(new SecretToken(LoginClient.session(response).getValue()).hash());
    }

    @Test
    void sessionIdentifiesUser() {
        assertThat(client.me(LoginClient.session(client.logIn(email, PASSWORD))))
                .hasStatusOk()
                .bodyJson().extractingPath("$.email").isEqualTo(email);
    }

    @Test
    void requestsWithoutValidSessionAreRejected() {
        assertThat(mvc.get().uri("/users/me")).hasStatus(401);
        assertThat(client.me(new Cookie(LoginCookie.SESSION.name(), SecretToken.generate().value()))).hasStatus(401);
        assertThat(mvc.get().uri("/actuator/metrics")).hasStatus(401);
    }

    @Test
    void wrongPasswordAndUnknownEmailLookTheSame() throws Exception {
        MvcTestResult wrongPassword = client.logIn(email, WRONG_PASSWORD);
        MvcTestResult unknownEmail = client.logIn("nobody-" + email, WRONG_PASSWORD);

        assertThat(wrongPassword).hasStatus(401);
        assertThat(unknownEmail).hasStatus(401);
        assertThat(unknownEmail.getResponse().getContentAsString())
                .isEqualTo(wrongPassword.getResponse().getContentAsString())
                .contains("login_failed");
    }

    @Test
    void countsReasonForFailurePrivately() {
        double unknown = logins("unknown_email");
        double wrong = logins("wrong_password");

        client.logIn("nobody-" + email, PASSWORD);
        client.logIn(email, WRONG_PASSWORD);

        assertThat(logins("unknown_email")).isEqualTo(unknown + 1);
        assertThat(logins("wrong_password")).isEqualTo(wrong + 1);
    }

    @Test
    void logoutEndsOnlyThatSession() {
        Cookie laptop = LoginClient.session(client.logIn(email, PASSWORD));
        Cookie phone = LoginClient.session(client.logIn(email, PASSWORD));

        assertThat(client.logOut(laptop)).hasStatus(204);

        assertThat(client.me(laptop)).hasStatus(401);
        assertThat(client.me(phone)).hasStatusOk();
    }

    @Test
    void logoutEverywhereEndsEverySessionImmediately() {
        Cookie laptop = LoginClient.session(client.logIn(email, PASSWORD));
        Cookie phone = LoginClient.session(client.logIn(email, PASSWORD));

        assertThat(client.logOutEverywhere(phone)).hasStatus(204);

        assertThat(client.me(laptop)).hasStatus(401);
        assertThat(client.me(phone)).hasStatus(401);
    }

    @Test
    void requestWithoutCsrfTokenIsRejected() {
        Cookie session = LoginClient.session(client.logIn(email, PASSWORD));

        assertThat(mvc.delete().uri("/sessions").cookie(session)).hasStatus(403);

        assertThat(client.me(session)).hasStatusOk();
    }

    @Test
    void requestWithWrongCsrfTokenIsRejected() {
        Cookie session = LoginClient.session(client.logIn(email, PASSWORD));

        assertThat(mvc.delete().uri("/sessions").cookie(session, client.csrf(session)).header("X-XSRF-TOKEN", "wrong"))
                .hasStatus(403);

        assertThat(client.me(session)).hasStatusOk();
    }

    @Test
    void csrfTokenLastsForWholeSession() {
        MvcTestResult login = client.logIn(email, PASSWORD);
        Cookie session = LoginClient.session(login);
        String token = lastCsrfToken(login);
        Cookie csrf = new Cookie("XSRF-TOKEN", token);

        MvcTestResult read = mvc.get().uri("/users/me").cookie(session, csrf).exchange();
        MvcTestResult change = mvc.post().uri("/accounts").cookie(session, csrf).header("X-XSRF-TOKEN", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\": \"current\"}").exchange();

        assertThat(read).hasStatusOk();
        assertThat(change).hasStatus(201);
        assertThat(csrfTokens(read)).isEmpty();
        assertThat(csrfTokens(change)).isEmpty();
    }

    @Test
    void loginReplacesCsrfTokenThatWasAlreadyThere() {
        MvcTestResult login = client.logIn(email, PASSWORD, new Cookie("XSRF-TOKEN", "planted"));

        assertThat(lastCsrfToken(login)).isNotBlank().isNotEqualTo("planted");
    }

    @Test
    void failedLoginKeepsCsrfToken() {
        MvcTestResult login = client.logIn(email, WRONG_PASSWORD, new Cookie("XSRF-TOKEN", "existing"));

        assertThat(login).hasStatus(401);
        assertThat(csrfTokens(login)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "last_active_at = last_active_at - interval '16 minutes'",
        "expires_at = expires_at - interval '13 hours'"
    })
    void expiredSessionIsRejectedAndCleanedUp(String change) {
        Cookie session = LoginClient.session(client.logIn(email, PASSWORD));
        age(change);

        assertThat(client.me(session)).hasStatus(401);

        cleanup.deleteExpired();
        assertThat(jdbc.sql("SELECT count(*) FROM sessions WHERE user_id = :userId")
                .param("userId", userId).query(Integer.class).single()).isZero();
    }

    @Test
    void activityKeepsSessionAlive() {
        Cookie session = LoginClient.session(client.logIn(email, PASSWORD));
        age("last_active_at = last_active_at - interval '10 minutes'");
        assertThat(client.me(session)).hasStatusOk();
        age("last_active_at = last_active_at - interval '10 minutes'");

        assertThat(client.me(session)).hasStatusOk();
    }

    @Test
    void signInHistorySurvivesLogout() {
        client.logIn(email, WRONG_PASSWORD);
        Cookie session = LoginClient.session(client.logIn(email, PASSWORD));
        client.logOutEverywhere(session);

        assertThat(jdbc.sql("""
                        SELECT type FROM security_events
                        WHERE user_id = :userId AND ip_address = :ipAddress AND device = 'Test browser'
                        ORDER BY created_at
                        """)
                .param("userId", userId)
                .param("ipAddress", ipAddress)
                .query(String.class).list())
                .containsExactly("LOGIN_FAILED", "LOGIN_SUCCEEDED", "LOGGED_OUT_EVERYWHERE");
    }

    @Test
    void unknownEmailIsRecordedWithoutUser() {
        client.logIn("nobody-" + email, PASSWORD);

        assertThat(jdbc.sql("SELECT count(*) FROM security_events WHERE user_id IS NULL AND ip_address = :ipAddress")
                .param("ipAddress", ipAddress)
                .query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void simultaneousGuessesCannotExceedAccountLimit() throws Exception {
        List<Callable<MvcTestResult>> guesses = IntStream.range(0, 15)
                .<Callable<MvcTestResult>>mapToObj(i -> () -> client.logIn(email, WRONG_PASSWORD, LoginClient.randomIpAddress()))
                .toList();
        List<Integer> statuses;

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            statuses = executor.invokeAll(guesses).stream()
                    .map(response -> response.resultNow().getResponse().getStatus())
                    .toList();
        }

        assertThat(statuses).filteredOn(status -> status == 401).hasSize(10);
        assertThat(statuses).filteredOn(status -> status == 429).hasSize(5);
        assertThat(client.logIn(email, PASSWORD)).hasStatus(429).headers().containsHeader("Retry-After");
    }

    @Test
    void accountLimitAppliesToUnknownEmails() {
        String unknown = "nobody-" + email;
        IntStream.range(0, 10).forEach(i -> client.logIn(unknown, WRONG_PASSWORD));

        assertThat(client.logIn(unknown, WRONG_PASSWORD)).hasStatus(429);
    }

    @Test
    void successfulLoginResetsAccountLimit() {
        IntStream.range(0, 9).forEach(i -> client.logIn(email, WRONG_PASSWORD));
        client.logIn(email, PASSWORD);

        IntStream.range(0, 9).forEach(i -> client.logIn(email, WRONG_PASSWORD));

        assertThat(client.logIn(email, PASSWORD)).hasStatus(204);
    }

    @Test
    void ipAddressLimitCoversManyAccounts() {
        IntStream.range(0, 100).forEach(i -> client.logIn(i + "-" + email, WRONG_PASSWORD));

        assertThat(client.logIn(email, PASSWORD)).hasStatus(429);
        assertThat(client.logIn(email, PASSWORD, LoginClient.randomIpAddress())).hasStatus(204);
    }

    private void age(String change) {
        jdbc.sql("UPDATE sessions SET " + change + " WHERE user_id = :userId").param("userId", userId).update();
    }

    private double logins(String outcome) {
        return meters.counter("ledger.logins", "outcome", outcome).count();
    }

    private static String lastCsrfToken(MvcTestResult response) {
        return csrfTokens(response).getLast();
    }

    private static List<String> csrfTokens(MvcTestResult response) {
        return response.getResponse().getHeaders("Set-Cookie").stream()
                .filter(header -> header.startsWith("XSRF-TOKEN="))
                .map(header -> header.substring("XSRF-TOKEN=".length()).split(";", 2)[0])
                .toList();
    }
}
