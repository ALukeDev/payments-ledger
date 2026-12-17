package io.github.alukedev.ledger.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.export.SimpleLogRecordProcessor;
import io.opentelemetry.sdk.testing.exporter.InMemoryLogRecordExporter;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class LogExporterTest {

    private final Logger log = LoggerFactory.getLogger(LogExporterTest.class);
    private final InMemoryLogRecordExporter exported = InMemoryLogRecordExporter.create();
    private final OpenTelemetrySdk openTelemetry = OpenTelemetrySdk.builder()
            .setLoggerProvider(SdkLoggerProvider.builder()
                    .addLogRecordProcessor(SimpleLogRecordProcessor.create(exported))
                    .build())
            .build();

    @Test
    void exportsIdsButNotOtherFields() {
        try (var exporter = new LogExporter(openTelemetry)) {
            log.atInfo().addKeyValue("user_id", "42").addKeyValue("email", "alice@example.com").log("Example");
        }

        assertThat(exported.getFinishedLogRecordItems()).singleElement().satisfies(record -> {
            assertThat(record.getAttributes().get(AttributeKey.stringKey("user_id"))).isEqualTo("42");
            assertThat(record.getAttributes().get(AttributeKey.stringKey("email"))).isNull();
        });
    }

    @Test
    void stopsExportingWhenClosed() {
        new LogExporter(openTelemetry).close();

        log.info("Example");

        assertThat(exported.getFinishedLogRecordItems()).isEmpty();
    }
}
