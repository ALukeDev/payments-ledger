package io.github.alukedev.ledger.registration;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
class RegistrationMetrics {

    private final MeterRegistry registry;

    RegistrationMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    void completion(String outcome) {
        registry.counter("ledger.registration.completions", "outcome", outcome).increment();
    }

    void request(String outcome) {
        registry.counter("ledger.registration.requests", "outcome", outcome).increment();
    }

    void email(String type, String outcome) {
        registry.counter("ledger.registration.emails", "type", type, "outcome", outcome).increment();
    }
}
