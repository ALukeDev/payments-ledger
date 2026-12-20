package io.github.alukedev.ledger.login;

import static io.github.alukedev.ledger.login.LoginClient.device;
import static io.github.alukedev.ledger.login.LoginClient.session;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.alukedev.ledger.ContainersTestConfiguration;
import io.github.alukedev.ledger.security.SecretToken;
import io.github.alukedev.ledger.user.UserRepository;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@SpringBootTest
@AutoConfigureMockMvc
@Import(ContainersTestConfiguration.class)
class TrustedDeviceTest {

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
    private ExpiredLoginDataCleanup cleanup;

    private LoginClient client;
    private final String email = "alice-" + UUID.randomUUID() + "@example.com";
    private UUID userId;

    @BeforeEach
    void createUser() {
        client = new LoginClient(mvc);
        userId = createUser(email);
    }

    @Test
    void loginTrustsDeviceAndStoresOnlyItsHash() {
        MvcTestResult response = client.logIn(email, PASSWORD);

        assertThat(response.getResponse().getHeaders("Set-Cookie"))
                .filteredOn(header -> header.startsWith("__Host-device="))
                .singleElement().asString()
                .contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/", "Max-Age=7776000");
        assertThat(deviceHashes()).containsExactly(new SecretToken(device(response).getValue()).hash());
    }

    @Test
    void trustedDeviceIsKeptOnLaterLogins() {
        Cookie device = device(client.logIn(email, PASSWORD));
        age("last_used_at = last_used_at - interval '20 days'");

        MvcTestResult again = client.logIn(email, PASSWORD, device);

        assertThat(device(again)).isNull();
        assertThat(deviceHashes()).hasSize(1);
        assertThat(jdbc.sql("SELECT last_used_at > now() - interval '1 minute' FROM trusted_devices "
                        + "WHERE user_id = :userId")
                .param("userId", userId).query(Boolean.class).single()).isTrue();
    }

    @Test
    void trustedDeviceSkipsAccountLimit() {
        Cookie device = device(client.logIn(email, PASSWORD));
        useUpAccountLimit();

        assertThat(client.logIn(email, PASSWORD)).hasStatus(429);
        assertThat(client.logIn(email, PASSWORD, device)).hasStatus(204);
    }

    @Test
    void wrongPasswordsFromTrustedDeviceAreStillLimited() {
        Cookie device = device(client.logIn(email, PASSWORD));
        IntStream.range(0, 10).forEach(i -> client.logIn(email, WRONG_PASSWORD, device));

        assertThat(client.logIn(email, PASSWORD, device)).hasStatus(429);
    }

    @Test
    void deviceIsOnlyTrustedForItsOwnAccount() {
        String bob = "bob-" + UUID.randomUUID() + "@example.com";
        createUser(bob);
        Cookie aliceDevice = device(client.logIn(email, PASSWORD));
        IntStream.range(0, 10).forEach(i -> client.logIn(bob, WRONG_PASSWORD));

        assertThat(client.logIn(bob, PASSWORD, aliceDevice)).hasStatus(429);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "last_used_at = last_used_at - interval '31 days'",
        "expires_at = now() - interval '1 second'"
    })
    void expiredDeviceIsNotTrustedAndIsCleanedUp(String change) {
        Cookie device = device(client.logIn(email, PASSWORD));
        age(change);
        useUpAccountLimit();

        assertThat(client.logIn(email, PASSWORD, device)).hasStatus(429);

        cleanup.deleteExpired();
        assertThat(deviceHashes()).isEmpty();
    }

    @Test
    void logoutEverywhereRevokesTrustedDevices() {
        MvcTestResult login = client.logIn(email, PASSWORD);
        Cookie device = device(login);

        assertThat(client.logOutEverywhere(session(login))).hasStatus(204);

        assertThat(deviceHashes()).isEmpty();
        useUpAccountLimit();
        assertThat(client.logIn(email, PASSWORD, device)).hasStatus(429);
    }

    private void useUpAccountLimit() {
        IntStream.range(0, 10).forEach(i -> client.logIn(email, WRONG_PASSWORD));
    }

    private UUID createUser(String address) {
        return users.createUnlessRegistered(address, "Test user", passwordEncoder.encode(PASSWORD), Instant.now())
                .orElseThrow();
    }

    private List<byte[]> deviceHashes() {
        return jdbc.sql("SELECT token_hash FROM trusted_devices WHERE user_id = :userId")
                .param("userId", userId).query(byte[].class).list();
    }

    private void age(String change) {
        jdbc.sql("UPDATE trusted_devices SET " + change + " WHERE user_id = :userId")
                .param("userId", userId).update();
    }
}
