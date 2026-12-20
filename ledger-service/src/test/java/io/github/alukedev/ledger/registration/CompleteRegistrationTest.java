package io.github.alukedev.ledger.registration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.alukedev.ledger.BreachedPasswordServer;
import io.github.alukedev.ledger.ContainersTestConfiguration;
import io.github.alukedev.ledger.Mailbox;
import io.github.alukedev.ledger.security.SecretToken;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@SpringBootTest
@AutoConfigureMockMvc
@Import(ContainersTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class CompleteRegistrationTest {

    private static final String PASSWORD = "seven quiet otters paint";
    private static final String BREACHED_PASSWORD = "password password";

    @TestConfiguration(proxyBeanMethods = false)
    static class BreachCheckConfiguration {

        @Bean
        BreachedPasswordServer breachedPasswordServer() throws Exception {
            return new BreachedPasswordServer(BREACHED_PASSWORD);
        }

        @Bean
        DynamicPropertyRegistrar breachCheckProperties(BreachedPasswordServer server) {
            return registry -> registry.add("ledger.passwords.breach-check-url", server::url);
        }
    }

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private Mailbox mailbox;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private RegistrationLinkRepository links;

    @Autowired
    private MeterRegistry meters;

    @Autowired
    private BreachedPasswordServer breachedPasswords;

    private final String email = "alice-" + UUID.randomUUID() + "@example.com";
    private final SecretToken token = SecretToken.generate();

    @BeforeEach
    void requestLink() {
        breachedPasswords.setAvailable(true);
        links.saveUnlessRecentlySent(email, token, Instant.now(), Duration.ofHours(1), Duration.ofMinutes(1));
    }

    @Test
    void createsUserWithHashedPassword() {
        assertThat(complete(PASSWORD)).hasStatus(201).body().isEmpty();

        Map<String, Object> user = user();
        assertThat(user.get("name")).isEqualTo("Alice");
        assertThat((String) user.get("password_hash")).startsWith("$argon2id$v=19$m=19456,t=2,p=1$");
        assertThat(passwordEncoder.matches(PASSWORD, (String) user.get("password_hash"))).isTrue();
    }

    @Test
    void countsEachOutcome() {
        double created = completions("created");
        double breached = completions("password_breached");
        double invalid = completions("link_invalid");

        complete(BREACHED_PASSWORD);
        complete(PASSWORD);
        complete(PASSWORD);

        assertThat(completions("created")).isEqualTo(created + 1);
        assertThat(completions("password_breached")).isEqualTo(breached + 1);
        assertThat(completions("link_invalid")).isEqualTo(invalid + 1);
    }

    @Test
    void linkWorksOnce() {
        complete(PASSWORD);

        assertInvalidLink(complete(PASSWORD));
        assertThat(userCount()).isEqualTo(1);
    }

    @Test
    void simultaneousRequestsCreateOneUser() throws Exception {
        List<Callable<MvcTestResult>> requests =
                IntStream.range(0, 5).<Callable<MvcTestResult>>mapToObj(i -> () -> complete(PASSWORD)).toList();
        List<Integer> statuses;

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            statuses = executor.invokeAll(requests).stream()
                    .map(response -> response.resultNow().getResponse().getStatus())
                    .toList();
        }

        assertThat(statuses).containsExactlyInAnyOrder(201, 410, 410, 410, 410);
        assertThat(userCount()).isEqualTo(1);
    }

    @Test
    void rejectsExpiredLink() {
        jdbc.sql("UPDATE registration_links SET expires_at = now() - interval '1 second' WHERE email = :email")
                .param("email", email)
                .update();

        assertInvalidLink(complete(PASSWORD));
        assertThat(userCount()).isZero();
    }

    @Test
    void breachedPasswordLeavesLinkUsable() {
        assertThat(complete(BREACHED_PASSWORD))
                .hasStatus(422)
                .bodyJson().extractingPath("$.code").isEqualTo("password_breached");

        assertThat(complete(PASSWORD)).hasStatus(201);
    }

    @Test
    void allowsRegistrationWhenBreachCheckIsDown() {
        breachedPasswords.setAvailable(false);

        assertThat(complete(PASSWORD)).hasStatus(201);
    }

    @ParameterizedTest
    @ValueSource(ints = {14, 129})
    void rejectsPasswordLengthWithoutLoggingIt(int length, CapturedOutput output) {
        String password = "x".repeat(length);

        assertThat(complete(password)).hasStatus(400);

        assertThat(output).doesNotContain(password);
        assertThat(userCount()).isZero();
    }

    @Test
    void registeredAddressIsToldByEmailOnly() {
        complete(PASSWORD);

        assertThat(mvc.post()
                .uri("/registrations")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\"}".formatted(email)))
                .hasStatus(202)
                .body().isEmpty();

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(mailbox.messagesTo(email)).singleElement().asString()
                        .contains("you already have one")
                        .doesNotContain("token="));
    }

    private MvcTestResult complete(String password) {
        return mvc.post()
                .uri("/registrations/complete")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"token": "%s", "name": " Alice ", "password": "%s"}
                        """.formatted(token.value(), password))
                .exchange();
    }

    private static void assertInvalidLink(MvcTestResult response) {
        assertThat(response)
                .hasStatus(410)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().extractingPath("$.code").isEqualTo("registration_link_invalid");
    }

    private double completions(String outcome) {
        return meters.counter("ledger.registration.completions", "outcome", outcome).count();
    }

    private Map<String, Object> user() {
        return jdbc.sql("SELECT * FROM users WHERE email = :email").param("email", email).query().singleRow();
    }

    private int userCount() {
        return jdbc.sql("SELECT count(*) FROM users WHERE email = :email")
                .param("email", email)
                .query(Integer.class)
                .single();
    }
}
