package io.github.alukedev.notifications;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.util.backoff.ExponentialBackOff;
import tools.jackson.core.JacksonException;

@Configuration(proxyBeanMethods = false)
class KafkaConfiguration {

    private static final Logger log = LoggerFactory.getLogger(KafkaConfiguration.class);

    @Bean
    DefaultErrorHandler errorHandler(
            KafkaOperations<Object, Object> kafka, NotificationsProperties properties, MeterRegistry meters) {
        Counter deadLettered = meters.counter("notifications.events", "outcome", "dead_lettered");
        var deadLetters = new DeadLetterPublishingRecoverer(kafka);
        ExponentialBackOff limited = backOff(properties.retry());
        limited.setMaxAttempts(properties.retry().retries());
        ExponentialBackOff unlimited = backOff(properties.retry());

        var handler = new DefaultErrorHandler((message, exception) -> {
            deadLetters.accept(message, exception);
            deadLettered.increment();
            log.atError()
                    .addKeyValue("transfer_id", message.key())
                    .log("Event moved to the dead-letter topic: {}",
                            NestedExceptionUtils.getMostSpecificCause(exception).getClass().getSimpleName());
        }, limited);
        handler.setBackOffFunction((message, exception) -> isDatabaseDown(exception) ? unlimited : limited);
        handler.addNotRetryableExceptions(JacksonException.class, IllegalArgumentException.class);
        return handler;
    }

    private static ExponentialBackOff backOff(NotificationsProperties.Retry retry) {
        var backOff = new ExponentialBackOff(retry.firstDelay().toMillis(), 2);
        backOff.setMaxInterval(retry.longestDelay().toMillis());
        return backOff;
    }

    private static boolean isDatabaseDown(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof CannotCreateTransactionException
                    || cause instanceof DataAccessResourceFailureException
                    || cause instanceof TransientDataAccessException) {
                return true;
            }
        }
        return false;
    }
}
