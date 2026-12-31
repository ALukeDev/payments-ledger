package io.github.alukedev.ledger.account;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ledger.payees")
record PayeeProperties(@Positive int checksPerUser, @NotNull Duration checkWindow) {
}
