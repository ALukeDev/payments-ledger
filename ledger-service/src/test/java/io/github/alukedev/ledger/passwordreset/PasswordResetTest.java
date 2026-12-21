package io.github.alukedev.ledger.passwordreset;

import static io.github.alukedev.ledger.LoginClient.device;
import static io.github.alukedev.ledger.LoginClient.session;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.alukedev.ledger.BreachedPasswordServer;
import io.github.alukedev.ledger.IntegrationTest;
import io.github.alukedev.ledger.LoginClient;
import io.github.alukedev.ledger.Mailbox;
import io.github.alukedev.ledger.security.SecretToken;
import io.github.alukedev.ledger.user.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@IntegrationTest
class PasswordResetTest {

    private static final String OLD_PASSWORD = "seven quiet otters paint";
    private static final String NEW_PASSWORD = "nine brave herons dance";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private Mailbox mailbox;

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private PasswordResetLinkRepository links;

    @Autowired
    private ExpiredPasswordResetLinkCleanup cleanup;

    @Autowired
    private MeterRegistry meters;

    private LoginClient client;
    private final String email = "alice-" + UUID.randomUUID() + "@example.com";
    private final SecretToken token = SecretToken.generate();
    private UUID userId;

    @BeforeEach
    void createUser() {
        client = new LoginClient(mvc);
        userId = users.createUnlessRegistered(email, "Alice", passwordEncoder.encode(OLD_PASSWORD), Instant.now())
                .orElseThrow();
    }

    @Test
    void registeredAddressIsEmailedLinkAndUnknownAddressIsNot() {
        String unknown = "nobody-" + email;
        double sent = emails("reset_link");

        assertThat(request(email.toUpperCase())).hasStatus(202).body().isEmpty();
        assertThat(request(unknown)).hasStatus(202).body().isEmpty();

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(mailbox.messagesTo(email)).singleElement().asString()
                        .contains("https://app.ledger.test/password-reset/complete#token=", "15 minutes"));
        assertThat(mailbox.messagesTo(unknown)).isEmpty();
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(emails("reset_link")).isGreaterThanOrEqualTo(sent + 1));
    }

    @Test
    void ipAddressLimitCountsRegisteredAndUnknownAddressesAlike() {
        String ipAddress = LoginClient.randomIpAddress();
        double rejected = resets("too_many_attempts");
        IntStream.range(0, 5).forEach(i -> {
            assertThat(request(email, ipAddress)).hasStatus(202);
            assertThat(request(i + "-nobody-" + email, ipAddress)).hasStatus(202);
        });

        assertThat(request(email, ipAddress))
                .hasStatus(429)
                .bodyJson().extractingPath("$.code").isEqualTo("too_many_attempts");
        assertThat(resets("too_many_attempts")).isEqualTo(rejected + 1);
        assertThat(request(email, LoginClient.randomIpAddress())).hasStatus(202);
    }

    @Test
    void resetChangesPasswordAndEndsEverySessionAndDevice() {
        MvcTestResult login = client.logIn(email, OLD_PASSWORD);
        Cookie oldSession = session(login);
        Cookie oldDevice = device(login);
        saveLink(token);

        MvcTestResult reset = complete(token, NEW_PASSWORD);

        assertThat(reset).hasStatus(204);
        assertThat(session(reset)).isNull();
        assertThat(client.me(oldSession)).hasStatus(401);
        assertThat(count("trusted_devices", "user_id = :userId")).isZero();
        assertThat(client.logIn(email, OLD_PASSWORD, oldDevice)).hasStatus(401);
        assertThat(client.logIn(email, NEW_PASSWORD)).hasStatus(204);
        assertThat(count("security_events", "user_id = :userId AND type = 'PASSWORD_RESET'")).isEqualTo(1);
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(mailbox.messagesTo(email)).singleElement().asString()
                        .contains("Your password was just changed"));
    }

    @Test
    void resetLiftsAccountLimit() {
        IntStream.range(0, 10).forEach(i -> client.logIn(email, OLD_PASSWORD + "x"));
        assertThat(client.logIn(email, OLD_PASSWORD)).hasStatus(429);
        saveLink(token);

        complete(token, NEW_PASSWORD);

        assertThat(client.logIn(email, NEW_PASSWORD)).hasStatus(204);
    }

    @Test
    void linkWorksOnce() {
        saveLink(token);
        complete(token, NEW_PASSWORD);

        assertInvalidLink(complete(token, "ten patient owls glide"));
        assertThat(client.logIn(email, NEW_PASSWORD)).hasStatus(204);
    }

    @Test
    void expiredLinkIsRejectedAndCleanedUp() {
        saveLink(token);
        jdbc.sql("UPDATE password_reset_links SET expires_at = now() - interval '1 second' WHERE email = :email")
                .param("email", email).update();

        assertInvalidLink(complete(token, NEW_PASSWORD));
        assertThat(client.logIn(email, OLD_PASSWORD)).hasStatus(204);

        cleanup.deleteExpired();
        assertThat(count("password_reset_links", "email = :email")).isZero();
    }

    @Test
    void newLinkReplacesOldOne() {
        SecretToken newer = SecretToken.generate();
        saveLink(token);
        links.saveUnlessRecentlySent(email, newer, Instant.now(), Duration.ofMinutes(15), Duration.ZERO);

        assertInvalidLink(complete(token, NEW_PASSWORD));
        assertThat(complete(newer, NEW_PASSWORD)).hasStatus(204);
    }

    @Test
    void breachedPasswordLeavesLinkUsable() {
        saveLink(token);
        double breached = resets("password_breached");

        assertThat(complete(token, BreachedPasswordServer.BREACHED_PASSWORD))
                .hasStatus(422)
                .bodyJson().extractingPath("$.code").isEqualTo("password_breached");

        assertThat(resets("password_breached")).isEqualTo(breached + 1);
        assertThat(complete(token, NEW_PASSWORD)).hasStatus(204);
    }

    private MvcTestResult request(String address) {
        return request(address, LoginClient.randomIpAddress());
    }

    private MvcTestResult request(String address, String ipAddress) {
        return mvc.post().uri("/password-resets")
                .with(request -> {
                    request.setRemoteAddr(ipAddress);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\"}".formatted(address))
                .exchange();
    }

    private MvcTestResult complete(SecretToken link, String password) {
        return mvc.post().uri("/password-resets/complete")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\": \"%s\", \"password\": \"%s\"}".formatted(link.value(), password))
                .exchange();
    }

    private void saveLink(SecretToken link) {
        links.saveUnlessRecentlySent(email, link, Instant.now(), Duration.ofMinutes(15), Duration.ofMinutes(1));
    }

    private static void assertInvalidLink(MvcTestResult response) {
        assertThat(response)
                .hasStatus(410)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().extractingPath("$.code").isEqualTo("password_reset_link_invalid");
    }

    private int count(String table, String condition) {
        return jdbc.sql("SELECT count(*) FROM " + table + " WHERE " + condition)
                .params(Map.of("userId", userId, "email", email))
                .query(Integer.class).single();
    }

    private double resets(String outcome) {
        return meters.counter("ledger.password-resets", "outcome", outcome).count();
    }

    private double emails(String type) {
        return meters.counter("ledger.emails", "type", type, "outcome", "sent").count();
    }
}
