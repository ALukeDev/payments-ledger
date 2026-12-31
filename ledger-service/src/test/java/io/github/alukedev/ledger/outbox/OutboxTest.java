package io.github.alukedev.ledger.outbox;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.alukedev.ledger.IntegrationTest;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;

@IntegrationTest
class OutboxTest {

    @Autowired
    private Outbox outbox;

    @Test
    void refusesEventsOutsideTransaction() {
        assertThatThrownBy(() -> outbox.add(new TestEvent(UUID.randomUUID()), Instant.now()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    private record TestEvent(UUID messageKey) implements Event {

        @Override
        public String eventType() {
            return "test.happened";
        }
    }
}
