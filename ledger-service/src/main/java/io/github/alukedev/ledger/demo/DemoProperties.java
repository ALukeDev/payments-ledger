package io.github.alukedev.ledger.demo;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ledger.demo")
record DemoProperties(
        boolean enabled,
        @Positive int maxUsers,
        @Positive int usersPerIpAddress,
        @NotNull Duration requestWindow) {
}
