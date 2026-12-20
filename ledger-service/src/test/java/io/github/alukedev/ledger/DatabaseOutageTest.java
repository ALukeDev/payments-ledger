package io.github.alukedev.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.alukedev.ledger.security.SecretToken;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.testcontainers.postgresql.PostgreSQLContainer;

@IntegrationTest
@TestPropertySource(properties = "spring.datasource.hikari.connection-timeout=1000")
@DirtiesContext
class DatabaseOutageTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private PostgreSQLContainer postgres;

    @Test
    void instanceStaysLiveAndRequestsGetServiceUnavailable() {
        postgres.stop();

        assertThat(mvc.get().uri("/actuator/health")).hasStatus(503);
        assertThat(mvc.get().uri("/actuator/health/liveness")).hasStatusOk();
        assertThat(mvc.get().uri("/actuator/health/readiness")).hasStatusOk();
        assertServiceUnavailable(mvc.post().uri("/registrations")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"alice@example.com\"}")
                .exchange());
        assertServiceUnavailable(mvc.get().uri("/accounts")
                .cookie(new Cookie("__Host-session", SecretToken.generate().value()))
                .exchange());
    }

    private static void assertServiceUnavailable(MvcTestResult response) {
        assertThat(response)
                .hasStatus(503)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .headers().hasValue("Retry-After", "10");
        assertThat(response).bodyJson().extractingPath("$.code").isEqualTo("service_unavailable");
    }
}
