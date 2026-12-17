package io.github.alukedev.ledger.registration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.alukedev.ledger.ContainersTestConfiguration;
import io.github.alukedev.ledger.Mailbox;
import io.github.alukedev.ledger.security.SecretToken;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@SpringBootTest
@AutoConfigureMockMvc
@Import(ContainersTestConfiguration.class)
class StartRegistrationTest {

    private static final Pattern LINK =
            Pattern.compile("https://app\\.ledger\\.test/register/complete#token=([A-Za-z0-9_-]{43})\\s");

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private Mailbox mailbox;

    private final String email = "alice-" + UUID.randomUUID() + "@example.com";

    @Test
    void emailsLinkAndStoresOnlyItsHash() {
        assertThat(register(email)).hasStatus(202).body().isEmpty();

        awaitEmails(1);
        String token = tokenIn(mailbox.messagesTo(email).getFirst());
        assertThat(storedHash()).isEqualTo(new SecretToken(token).hash());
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

    private MvcTestResult register(String address) {
        return mvc.post()
                .uri("/registrations")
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

    private static String tokenIn(String message) {
        Matcher matcher = LINK.matcher(message);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }
}
