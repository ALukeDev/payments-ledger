package io.github.alukedev.ledger.email;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ledger.mail")
record MailProperties(@NotBlank String from) {
}
