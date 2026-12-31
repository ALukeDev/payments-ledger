package io.github.alukedev.ledger.outbox;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("ledger.outbox")
record OutboxProperties(String topic, Duration relayInterval, int batchSize, Duration retention) {
}
