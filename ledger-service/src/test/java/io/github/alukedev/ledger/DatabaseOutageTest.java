package io.github.alukedev.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = "spring.datasource.hikari.connection-timeout=1000")
@AutoConfigureMockMvc
@Import(ContainersTestConfiguration.class)
@DirtiesContext
class DatabaseOutageTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private PostgreSQLContainer postgres;

    @Test
    void instanceStaysLiveAndReady() {
        postgres.stop();

        assertThat(mvc.get().uri("/actuator/health")).hasStatus(503);
        assertThat(mvc.get().uri("/actuator/health/liveness")).hasStatusOk();
        assertThat(mvc.get().uri("/actuator/health/readiness")).hasStatusOk();
    }
}
