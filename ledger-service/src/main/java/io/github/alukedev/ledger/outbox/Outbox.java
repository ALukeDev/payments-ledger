package io.github.alukedev.ledger.outbox;

import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Component
public class Outbox {

    private final OutboxRepository events;
    private final JsonMapper json;

    Outbox(OutboxRepository events, JsonMapper json) {
        this.events = events;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void add(Event event, Instant now) {
        events.save(event.eventType(), event.messageKey(), json.writeValueAsString(event), now);
    }
}
