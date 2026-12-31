package io.github.alukedev.ledger.outbox;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.support.ProducerListener;

@Configuration(proxyBeanMethods = false)
class OutboxConfiguration {

    // Replaces the default listener, which logs the key and payload of every failed event.
    @Bean
    ProducerListener<Object, Object> producerListener() {
        return new ProducerListener<>() {
        };
    }
}
