package io.github.alukedev.ledger.observability;

import io.opentelemetry.api.OpenTelemetry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty("management.opentelemetry.otlp.endpoint")
class LogExportConfiguration {

    @Bean
    LogExporter logExporter(OpenTelemetry openTelemetry) {
        return new LogExporter(openTelemetry);
    }
}
