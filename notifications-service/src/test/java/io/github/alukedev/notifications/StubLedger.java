package io.github.alukedev.notifications;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

class StubLedger implements AutoCloseable {

    private final HttpServer server;
    private final Map<String, String> emails = new ConcurrentHashMap<>();
    private volatile boolean available = true;
    private volatile String lastTraceParent = "";

    StubLedger() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/internal/accounts/", this::respond);
        server.start();
    }

    String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    void setEmail(UUID accountId, String email) {
        emails.put("/internal/accounts/" + accountId + "/contact", email);
    }

    void setAvailable(boolean available) {
        this.available = available;
    }

    String lastTraceParent() {
        return lastTraceParent;
    }

    private void respond(HttpExchange exchange) throws IOException {
        try (exchange) {
            lastTraceParent = String.valueOf(exchange.getRequestHeaders().getFirst("traceparent"));
            String email = emails.get(exchange.getRequestURI().getPath());
            if (!available) {
                exchange.sendResponseHeaders(503, -1);
            } else if (!"Bearer test-service-token".equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                exchange.sendResponseHeaders(401, -1);
            } else if (email == null) {
                exchange.sendResponseHeaders(404, -1);
            } else if (email.isEmpty()) {
                exchange.sendResponseHeaders(204, -1);
            } else {
                byte[] body = "{\"email\": \"%s\"}".formatted(email).getBytes(UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
