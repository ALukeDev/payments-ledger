package io.github.alukedev.ledger.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.alukedev.ledger.ContainersTestConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
@Import(ContainersTestConfiguration.class)
class UntrustedForwardedHeaderTest {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void headerIsIgnoredWhenNoProxyIsTrusted() {
        ClientAddressProbe probe = new ClientAddressProbe(port, jdbc);

        assertThat(probe.recordedAddress("203.0.113.9")).isEqualTo("127.0.0.1");
    }
}
