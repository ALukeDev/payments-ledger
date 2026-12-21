package io.github.alukedev.ledger.registration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ledger.registration")
public record RegistrationProperties(
        @NotNull URI completionPage,
        @NotBlank String mailFrom,
        @NotNull Duration linkLifetime,
        @NotNull Duration resendCooldown,
        @Positive int requestsPerIpAddress,
        @NotNull Duration requestWindow) {
}
