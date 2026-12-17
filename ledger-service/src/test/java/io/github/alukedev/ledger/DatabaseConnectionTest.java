package io.github.alukedev.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@Import(ContainersTestConfiguration.class)
class DatabaseConnectionTest {

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private Flyway flyway;

    @Test
    void connectsToPostgres() {
        String version = jdbc.sql("SELECT version()").query(String.class).single();

        assertThat(version).startsWith("PostgreSQL 18.");
    }

    @Test
    void hasNoPendingMigrations() {
        assertThat(flyway.info().pending()).isEmpty();
    }
}
