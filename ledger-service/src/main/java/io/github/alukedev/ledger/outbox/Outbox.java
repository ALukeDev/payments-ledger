package io.github.alukedev.ledger.outbox;

import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Component
public class Outbox {

    private final OutboxRepository events;
    private final JsonMapper json;
    private final Tracer tracer;
    private final Propagator propagator;

    Outbox(OutboxRepository events, JsonMapper json, Tracer tracer, Propagator propagator) {
        this.events = events;
        this.json = json;
        this.tracer = tracer;
        this.propagator = propagator;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void add(Event event, Instant now) {
        events.save(event.eventType(), event.messageKey(), json.writeValueAsString(event), currentTraceParent(), now);
    }

    private @Nullable String currentTraceParent() {
        TraceContext current = tracer.currentTraceContext().context();
        if (current == null) {
            return null;
        }
        Map<String, String> headers = new HashMap<>();
        propagator.inject(current, headers, Map::put);
        return headers.get("traceparent");
    }
}
