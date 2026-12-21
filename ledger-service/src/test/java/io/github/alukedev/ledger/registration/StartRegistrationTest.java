package io.github.alukedev.ledger.registration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.alukedev.ledger.IntegrationTest;
import io.github.alukedev.ledger.Mailbox;
import io.github.alukedev.ledger.security.SecretToken;
import io.github.alukedev.ledger.user.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@IntegrationTest
class StartRegistrationTest {

    private static final Pattern LINK =
            Pattern.compile("https://app\\.ledger\\.test/register/complete#token=([A-Za-z0-9_-]{43})\\s");

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private Mailbox mailbox;

    @Autowired
    private UserRepository users;

    @Autowired
    private MeterRegistry meters;

    private final String email = "alice-" + UUID.randomUUID() + "@example.com";
    private final String ipAddress = randomIpAddress();

    @Test
    void emailsLinkAndStoresOnlyItsHash() {
        double sent = emails("sign_up_link");

        assertThat(register(email)).hasStatus(202).body().isEmpty();

        awaitEmails(1);
        String token = tokenIn(mailbox.messagesTo(email).getFirst());
        assertThat(storedHash()).isEqualTo(new SecretToken(token).hash());
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(emails("sign_up_link")).isGreaterThanOrEqualTo(sent + 1));
    }

    @Test
    void repeatedRequestLooksTheSameButSendsNothing() {
        assertThat(register(email)).hasStatus(202).body().isEmpty();
        awaitEmails(1);
        byte[] firstHash = storedHash();

        assertThat(register(email.toUpperCase())).hasStatus(202).body().isEmpty();

        assertThat(storedHash()).isEqualTo(firstHash);
        assertEmailsStayAt(1);
    }

    @Test
    void requestAfterCooldownReplacesLink() {
        register(email);
        awaitEmails(1);
        byte[] firstHash = storedHash();
        jdbc.sql("UPDATE registration_links SET created_at = created_at - interval '2 minutes' WHERE email = :email")
                .param("email", email)
                .update();

        register(email);

        awaitEmails(2);
        assertThat(storedHash()).isNotEqualTo(firstHash);
    }

    @Test
    void simultaneousRequestsSendOneEmail() throws Exception {
        List<Callable<MvcTestResult>> requests =
                IntStream.range(0, 10).<Callable<MvcTestResult>>mapToObj(i -> () -> register(email)).toList();

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (var response : executor.invokeAll(requests)) {
                assertThat(response.get()).hasStatus(202);
            }
        }

        awaitEmails(1);
        assertEmailsStayAt(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-an-email", "a@example.com,b@example.com", "a@example.com\\nBcc: b@example.com"})
    void rejectsInvalidEmail(String invalid) {
        assertThat(register(invalid)).hasStatus(400).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void ipAddressLimitCountsNewAndRegisteredAddressesAlike() {
        double rejected = requests("too_many_attempts");
        IntStream.range(0, 5).forEach(i -> {
            String registered = "registered-" + UUID.randomUUID() + "@example.com";
            users.createUnlessRegistered(registered, "Registered", "unused", Instant.now());
            assertThat(register(registered)).hasStatus(202);
            assertThat(register("new-" + UUID.randomUUID() + "@example.com")).hasStatus(202);
        });

        assertThat(register(email))
                .hasStatus(429)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().extractingPath("$.code").isEqualTo("too_many_attempts");
        assertThat(register(email).getResponse().getHeader("Retry-After")).isNotBlank();
        assertThat(requests("too_many_attempts")).isEqualTo(rejected + 2);
        assertEmailsStayAt(0);
        assertThat(register(email, randomIpAddress())).hasStatus(202);
    }

    @Test
    void ipAddressLimitResetsAfterWindow() {
        IntStream.range(0, 10).forEach(i -> register("other-" + UUID.randomUUID() + "@example.com"));
        assertThat(register(email)).hasStatus(429);

        jdbc.sql("UPDATE login_attempts SET window_ends = now() - interval '1 second' WHERE subject_hash = :subject")
                .param("subject", new SecretToken("registration-ip:" + ipAddress).hash())
                .update();

        assertThat(register(email)).hasStatus(202);
    }

    private MvcTestResult register(String address) {
        return register(address, ipAddress);
    }

    private MvcTestResult register(String address, String from) {
        return mvc.post()
                .uri("/registrations")
                .with(request -> {
                    request.setRemoteAddr(from);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\"}".formatted(address))
                .exchange();
    }

    private byte[] storedHash() {
        return jdbc.sql("SELECT token_hash FROM registration_links WHERE email = :email")
                .param("email", email)
                .query(byte[].class)
                .single();
    }

    private void awaitEmails(int count) {
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(mailbox.messagesTo(email)).hasSize(count));
    }

    private void assertEmailsStayAt(int count) {
        await().during(Duration.ofSeconds(1))
                .atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> assertThat(mailbox.messagesTo(email)).hasSize(count));
    }

    private double requests(String outcome) {
        return meters.counter("ledger.registration.requests", "outcome", outcome).count();
    }

    private double emails(String type) {
        return meters.counter("ledger.emails", "type", type, "outcome", "sent").count();
    }

    private static String randomIpAddress() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return "10.%d.%d.%d".formatted(random.nextInt(256), random.nextInt(256), random.nextInt(256));
    }

    private static String tokenIn(String message) {
        Matcher matcher = LINK.matcher(message);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }
}
