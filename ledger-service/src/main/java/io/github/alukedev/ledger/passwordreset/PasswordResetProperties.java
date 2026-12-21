package io.github.alukedev.ledger.passwordreset;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ledger.password-reset")
record PasswordResetProperties(
        @NotNull URI page,
        @NotNull Duration linkLifetime,
        @NotNull Duration resendCooldown,
        @Positive int requestsPerIpAddress,
        @NotNull Duration requestWindow) {
}
