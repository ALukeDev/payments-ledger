package io.github.alukedev.ledger.login;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ledger.login")
record LoginProperties(
        @NotNull Duration sessionLifetime,
        @NotNull Duration idleTimeout,
        @NotNull Duration activityInterval,
        @NotNull Duration reauthenticationLifetime,
        @NotNull Duration attemptWindow,
        @Positive int attemptsPerAccount,
        @Positive int attemptsPerIpAddress,
        @NotNull Duration deviceLifetime,
        @NotNull Duration deviceIdleTimeout) {
}
