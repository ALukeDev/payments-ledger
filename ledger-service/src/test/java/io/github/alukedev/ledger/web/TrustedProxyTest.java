package io.github.alukedev.ledger.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.alukedev.ledger.ContainersTestConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "management.server.port=0",
            "server.tomcat.remoteip.internal-proxies=127[.]0[.]0[.]1|10[.]0[.]0[.][0-9]+"
        })
@Import(ContainersTestConfiguration.class)
class TrustedProxyTest {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcClient jdbc;

    private ClientAddressProbe probe;

    @BeforeEach
    void createProbe() {
        probe = new ClientAddressProbe(port, jdbc);
    }

    @Test
    void clientAddressComesFromTrustedProxy() {
        assertThat(probe.recordedAddress("203.0.113.9")).isEqualTo("203.0.113.9");
    }

    @Test
    void forgedEntriesLeftOfTheClientAreIgnored() {
        assertThat(probe.recordedAddress("198.51.100.7, 203.0.113.9")).isEqualTo("203.0.113.9");
    }

    @Test
    void chainOfTrustedProxiesIsSkipped() {
        assertThat(probe.recordedAddress("198.51.100.7, 203.0.113.9, 10.0.0.5")).isEqualTo("203.0.113.9");
    }

    @Test
    void proxyAddressIsUsedWithoutHeader() {
        assertThat(probe.recordedAddress(null)).isEqualTo("127.0.0.1");
    }
}
