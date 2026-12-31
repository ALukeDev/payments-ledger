package io.github.alukedev.ledger.web;

import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.client.RestClient;

final class ClientAddressProbe {

    private final RestClient http;
    private final JdbcClient jdbc;

    ClientAddressProbe(int port, JdbcClient jdbc) {
        this.http = RestClient.create("http://127.0.0.1:" + port);
        this.jdbc = jdbc;
    }

    String recordedAddress(@Nullable String forwardedFor) {
        String device = "Probe " + UUID.randomUUID();
        http.post().uri("/api/sessions")
                .headers(headers -> {
                    headers.set("User-Agent", device);
                    if (forwardedFor != null) {
                        headers.set("X-Forwarded-For", forwardedFor);
                    }
                })
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"email\": \"nobody-%s@example.com\", \"password\": \"seven quiet otters paint\"}"
                        .formatted(UUID.randomUUID()))
                .exchange((request, response) -> response.getStatusCode());
        return jdbc.sql("SELECT ip_address FROM security_events WHERE device = :device")
                .param("device", device)
                .query(String.class)
                .single();
    }
}
