package io.github.alukedev.ledger.outbox;

import static io.github.alukedev.ledger.database.Timestamps.utc;

import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Component
public class Outbox {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    Outbox(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void add(Event event, Instant now) {
        jdbc.sql("""
                        INSERT INTO outbox (event_type, message_key, payload, created_at)
                        VALUES (:type, :key, CAST(:payload AS jsonb), :now)
                        """)
                .param("type", event.eventType())
                .param("key", event.messageKey())
                .param("payload", json.writeValueAsString(event))
                .param("now", utc(now))
                .update();
    }
}
