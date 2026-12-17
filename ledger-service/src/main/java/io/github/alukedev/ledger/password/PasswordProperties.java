package io.github.alukedev.ledger.password;

import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ledger.passwords")
public record PasswordProperties(@NotNull URI breachCheckUrl, @NotNull Duration breachCheckTimeout) {
}
