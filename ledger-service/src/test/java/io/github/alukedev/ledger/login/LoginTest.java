package io.github.alukedev.ledger.login;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.alukedev.ledger.ContainersTestConfiguration;
import io.github.alukedev.ledger.security.SecretToken;
import io.github.alukedev.ledger.user.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@SpringBootTest
@AutoConfigureMockMvc
@Import(ContainersTestConfiguration.class)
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
    private final String ipAddress = randomIpAddress();
    private UUID userId;

    @BeforeEach
    void createUser() {
        userId = users.createUnlessRegistered(email, "Alice", passwordEncoder.encode(PASSWORD), Instant.now())
                .orElseThrow();
    }

    @Test
    void loginSetsProtectedCookieAndStoresOnlyItsHash() {
        MvcTestResult response = logIn(email.toUpperCase(), PASSWORD);

        assertThat(response).hasStatus(204);
        assertThat(response.getResponse().getHeaders("Set-Cookie"))
                .filteredOn(header -> header.startsWith("__Host-session="))
                .singleElement().asString()
                .contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/", "Max-Age=43200");
        byte[] stored = jdbc.sql("SELECT token_hash FROM sessions WHERE user_id = :userId")
                .param("userId", userId).query(byte[].class).single();
        assertThat(stored).isEqualTo(new SecretToken(sessionCookie(response).getValue()).hash());
    }

    @Test
    void sessionIdentifiesUser() {
        assertThat(me(sessionCookie(logIn(email, PASSWORD))))
                .hasStatusOk()
                .bodyJson().extractingPath("$.email").isEqualTo(email);
    }

    @Test
    void requestsWithoutValidSessionAreRejected() {
        assertThat(mvc.get().uri("/users/me")).hasStatus(401);
        assertThat(me(new Cookie(LoginCookie.SESSION.name(), SecretToken.generate().value()))).hasStatus(401);
        assertThat(mvc.get().uri("/actuator/metrics")).hasStatus(401);
    }

    @Test
    void wrongPasswordAndUnknownEmailLookTheSame() throws Exception {
        MvcTestResult wrongPassword = logIn(email, WRONG_PASSWORD);
        MvcTestResult unknownEmail = logIn("nobody-" + email, WRONG_PASSWORD);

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

        logIn("nobody-" + email, PASSWORD);
        logIn(email, WRONG_PASSWORD);

        assertThat(logins("unknown_email")).isEqualTo(unknown + 1);
        assertThat(logins("wrong_password")).isEqualTo(wrong + 1);
    }

    @Test
    void logoutEndsOnlyThatSession() {
        Cookie laptop = sessionCookie(logIn(email, PASSWORD));
        Cookie phone = sessionCookie(logIn(email, PASSWORD));

        assertThat(delete("/sessions/current", laptop)).hasStatus(204);

        assertThat(me(laptop)).hasStatus(401);
        assertThat(me(phone)).hasStatusOk();
    }

    @Test
    void logoutEverywhereEndsEverySessionImmediately() {
        Cookie laptop = sessionCookie(logIn(email, PASSWORD));
        Cookie phone = sessionCookie(logIn(email, PASSWORD));

        assertThat(delete("/sessions", phone)).hasStatus(204);

        assertThat(me(laptop)).hasStatus(401);
        assertThat(me(phone)).hasStatus(401);
    }

    @Test
    void requestWithoutCsrfTokenIsRejected() {
        Cookie session = sessionCookie(logIn(email, PASSWORD));

        assertThat(mvc.delete().uri("/sessions").cookie(session)).hasStatus(403);

        assertThat(me(session)).hasStatusOk();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "last_active_at = last_active_at - interval '16 minutes'",
        "expires_at = expires_at - interval '13 hours'"
    })
    void expiredSessionIsRejectedAndCleanedUp(String change) {
        Cookie session = sessionCookie(logIn(email, PASSWORD));
        age(change);

        assertThat(me(session)).hasStatus(401);

        cleanup.deleteExpired();
        assertThat(jdbc.sql("SELECT count(*) FROM sessions WHERE user_id = :userId")
                .param("userId", userId).query(Integer.class).single()).isZero();
    }

    @Test
    void activityKeepsSessionAlive() {
        Cookie session = sessionCookie(logIn(email, PASSWORD));
        age("last_active_at = last_active_at - interval '10 minutes'");
        assertThat(me(session)).hasStatusOk();
        age("last_active_at = last_active_at - interval '10 minutes'");

        assertThat(me(session)).hasStatusOk();
    }

    @Test
    void signInHistorySurvivesLogout() {
        logIn(email, WRONG_PASSWORD);
        Cookie session = sessionCookie(logIn(email, PASSWORD));
        delete("/sessions", session);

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
        logIn("nobody-" + email, PASSWORD);

        assertThat(jdbc.sql("SELECT count(*) FROM security_events WHERE user_id IS NULL AND ip_address = :ipAddress")
                .param("ipAddress", ipAddress)
                .query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void simultaneousGuessesCannotExceedAccountLimit() throws Exception {
        List<Callable<MvcTestResult>> guesses = IntStream.range(0, 15)
                .<Callable<MvcTestResult>>mapToObj(i -> () -> logIn(email, WRONG_PASSWORD, randomIpAddress()))
                .toList();
        List<Integer> statuses;

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            statuses = executor.invokeAll(guesses).stream()
                    .map(response -> response.resultNow().getResponse().getStatus())
                    .toList();
        }

        assertThat(statuses).filteredOn(status -> status == 401).hasSize(10);
        assertThat(statuses).filteredOn(status -> status == 429).hasSize(5);
        assertThat(logIn(email, PASSWORD)).hasStatus(429).headers().containsHeader("Retry-After");
    }

    @Test
    void accountLimitAppliesToUnknownEmails() {
        String unknown = "nobody-" + email;
        IntStream.range(0, 10).forEach(i -> logIn(unknown, WRONG_PASSWORD));

        assertThat(logIn(unknown, WRONG_PASSWORD)).hasStatus(429);
    }

    @Test
    void successfulLoginResetsAccountLimit() {
        IntStream.range(0, 9).forEach(i -> logIn(email, WRONG_PASSWORD));
        logIn(email, PASSWORD);

        IntStream.range(0, 9).forEach(i -> logIn(email, WRONG_PASSWORD));

        assertThat(logIn(email, PASSWORD)).hasStatus(204);
    }

    @Test
    void ipAddressLimitCoversManyAccounts() {
        IntStream.range(0, 100).forEach(i -> logIn(i + "-" + email, WRONG_PASSWORD));

        assertThat(logIn(email, PASSWORD)).hasStatus(429);
        assertThat(logIn(email, PASSWORD, randomIpAddress())).hasStatus(204);
    }

    private MvcTestResult logIn(String address, String password) {
        return logIn(address, password, ipAddress);
    }

    private MvcTestResult logIn(String address, String password, String from) {
        return mvc.post().uri("/sessions")
                .with(request -> {
                    request.setRemoteAddr(from);
                    return request;
                })
                .header("User-Agent", "Test browser")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(address, password))
                .exchange();
    }

    private MvcTestResult me(Cookie session) {
        return mvc.get().uri("/users/me").cookie(session).exchange();
    }

    private MvcTestResult delete(String path, Cookie session) {
        Cookie csrf = me(session).getResponse().getCookie("XSRF-TOKEN");
        return mvc.method(HttpMethod.DELETE).uri(path)
                .with(request -> {
                    request.setRemoteAddr(ipAddress);
                    return request;
                })
                .header("User-Agent", "Test browser")
                .header("X-XSRF-TOKEN", csrf.getValue())
                .cookie(session, csrf)
                .exchange();
    }

    private void age(String change) {
        jdbc.sql("UPDATE sessions SET " + change + " WHERE user_id = :userId").param("userId", userId).update();
    }

    private double logins(String outcome) {
        return meters.counter("ledger.logins", "outcome", outcome).count();
    }

    private static Cookie sessionCookie(MvcTestResult response) {
        return response.getResponse().getCookie(LoginCookie.SESSION.name());
    }

    private static String randomIpAddress() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return "10.%d.%d.%d".formatted(random.nextInt(256), random.nextInt(256), random.nextInt(256));
    }
}
