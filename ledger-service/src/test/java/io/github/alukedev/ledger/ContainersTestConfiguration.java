package io.github.alukedev.ledger;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

@TestConfiguration(proxyBeanMethods = false)
public class ContainersTestConfiguration {

    private static final int SMTP_PORT = 1025;
    private static final int HTTP_PORT = 8025;

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:18.7-alpine");
    }

    @Bean
    @ServiceConnection
    KafkaContainer kafka() {
        return new KafkaContainer("apache/kafka:4.4.0");
    }

    @Bean
    GenericContainer<?> mailpit() {
        return new GenericContainer<>("axllent/mailpit:v1.35.1")
                .withExposedPorts(SMTP_PORT, HTTP_PORT)
                .waitingFor(Wait.forHttp("/readyz").forPort(HTTP_PORT));
    }

    @Bean
    DynamicPropertyRegistrar mailProperties(GenericContainer<?> mailpit) {
        return registry -> {
            registry.add("spring.mail.host", mailpit::getHost);
            registry.add("spring.mail.port", () -> mailpit.getMappedPort(SMTP_PORT));
        };
    }

    @Bean
    BreachedPasswordServer breachedPasswordServer() throws Exception {
        return new BreachedPasswordServer();
    }

    @Bean
    DynamicPropertyRegistrar breachCheckProperties(BreachedPasswordServer server) {
        return registry -> registry.add("ledger.passwords.breach-check-url", server::url);
    }

    @Bean
    Mailbox mailbox(GenericContainer<?> mailpit) {
        return new Mailbox("http://%s:%d".formatted(mailpit.getHost(), mailpit.getMappedPort(HTTP_PORT)));
    }
}
