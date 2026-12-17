package io.github.alukedev.ledger.observability;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import org.slf4j.LoggerFactory;

class LogExporter implements AutoCloseable {

    private static final String EXPORTED_FIELDS = "*_id";

    private final Logger rootLogger;
    private final OpenTelemetryAppender appender;

    LogExporter(OpenTelemetry openTelemetry) {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        rootLogger = context.getLogger(Logger.ROOT_LOGGER_NAME);
        appender = new OpenTelemetryAppender();
        appender.setName("opentelemetry");
        appender.setContext(context);
        appender.setKeyValuePairAttributesIncluded(EXPORTED_FIELDS);
        appender.setOpenTelemetry(openTelemetry);
        appender.start();
        rootLogger.addAppender(appender);
    }

    @Override
    public void close() {
        rootLogger.detachAppender(appender);
        appender.stop();
    }
}
