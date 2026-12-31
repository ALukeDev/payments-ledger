package io.github.alukedev.ledger.outbox;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.UUID;

public interface Event {

    @JsonIgnore
    String eventType();

    @JsonIgnore
    UUID messageKey();
}
