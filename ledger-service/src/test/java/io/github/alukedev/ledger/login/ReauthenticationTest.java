package io.github.alukedev.ledger.login;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.alukedev.ledger.IntegrationTest;
import io.github.alukedev.ledger.LoginClient;
import io.github.alukedev.ledger.security.SecretToken;
import io.github.alukedev.ledger.user.UserRepository;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@IntegrationTest
class ReauthenticationTest {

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

    private final String email = "alice-" + UUID.randomUUID() + "@example.com";
    private LoginClient client;
    private UUID userId;
    private Cookie session;
    private Cookie device;

    @BeforeEach
    void logIn() {
        client = new LoginClient(mvc);
        userId = users.createUnlessRegistered(email, "Alice", passwordEncoder.encode(PASSWORD), Instant.now())
                .orElseThrow();
        MvcTestResult login = client.logIn(email, PASSWORD);
        session = LoginClient.session(login);
        device = LoginClient.device(login);
    }

    @Test
    void replacesSessionSoStolenCookieStopsWorking() {
        MvcTestResult response = reauthenticate(PASSWORD);

        assertThat(response).hasStatus(204);
        Cookie replacement = LoginClient.session(response);
        assertThat(replacement.getValue()).isNotEqualTo(session.getValue());
        assertThat(client.me(replacement)).hasStatusOk();
        assertThat(client.me(session)).hasStatus(401);
        assertThat(response.getResponse().getHeaders("Set-Cookie"))
                .filteredOn(header -> header.startsWith("__Host-session="))
                .singleElement().asString()
                .contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/");
    }

    @Test
    void doesNotMakeSessionLastLonger() {
        jdbc.sql("UPDATE sessions SET expires_at = expires_at - interval '11 hours' WHERE user_id = :userId")
                .param("userId", userId).update();
        Instant before = expiry(session);

        Cookie replacement = LoginClient.session(reauthenticate(PASSWORD));

        assertThat(expiry(replacement)).isEqualTo(before);
        assertThat(replacement.getMaxAge()).isBetween(3_500, 3_600);
    }

    @Test
    void wrongPasswordKeepsSessionAsItWas() {
        MvcTestResult response = reauthenticate(WRONG_PASSWORD);

        assertThat(response).hasStatus(422).bodyJson().extractingPath("$.code").isEqualTo("password_incorrect");
        assertThat(LoginClient.session(response)).isNull();
        assertThat(client.me(session)).hasStatusOk();
    }

    @Test
    void recordsBothOutcomes() {
        reauthenticate(WRONG_PASSWORD);
        reauthenticate(PASSWORD);

        assertThat(jdbc.sql("SELECT type FROM security_events WHERE user_id = :userId ORDER BY id")
                .param("userId", userId).query(String.class).list())
                .containsExactly("LOGIN_SUCCEEDED", "REAUTHENTICATION_FAILED", "REAUTHENTICATED");
    }

    @Test
    void wrongPasswordsCountTowardsLoginLimit() {
        for (int i = 0; i < 10; i++) {
            assertThat(reauthenticate(WRONG_PASSWORD)).hasStatus(422);
        }

        assertThat(reauthenticate(PASSWORD)).hasStatus(429);
        assertThat(client.logIn(email, PASSWORD)).hasStatus(429);
    }

    @Test
    void strangerUsingUpLoginLimitDoesNotBlockTrustedDevice() {
        for (int i = 0; i < 11; i++) {
            client.logIn(email, WRONG_PASSWORD);
        }

        assertThat(reauthenticate(PASSWORD)).hasStatus(429);
        assertThat(reauthenticate(PASSWORD, device)).hasStatus(204);
    }

    @Test
    void successResetsLimit() {
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < 9; i++) {
                assertThat(reauthenticate(WRONG_PASSWORD)).hasStatus(422);
            }
            MvcTestResult success = reauthenticate(PASSWORD);
            assertThat(success).hasStatus(204);
            session = LoginClient.session(success);
        }
    }

    @Test
    void needsSessionAndCsrfToken() {
        assertThat(mvc.post().uri("/sessions/current/reauthentication").cookie(session)
                .contentType(MediaType.APPLICATION_JSON).content(body(PASSWORD))).hasStatus(403);
        Cookie csrf = client.csrf(session);
        assertThat(mvc.post().uri("/sessions/current/reauthentication").cookie(csrf)
                .header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(body(PASSWORD))).hasStatus(401);
    }

    private MvcTestResult reauthenticate(String password, Cookie... extra) {
        Cookie csrf = client.csrf(session);
        var request = mvc.post().uri("/sessions/current/reauthentication")
                .cookie(session, csrf)
                .header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(password));
        if (extra.length > 0) {
            request.cookie(extra);
        }
        return request.exchange();
    }

    private static String body(String password) {
        return "{\"password\": \"%s\"}".formatted(password);
    }

    private Instant expiry(Cookie cookie) {
        return jdbc.sql("SELECT expires_at FROM sessions WHERE token_hash = :hash")
                .param("hash", new SecretToken(cookie.getValue()).hash()).query(Instant.class).single();
    }
}
