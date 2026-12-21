package io.github.alukedev.ledger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

public class BreachedPasswordServer implements AutoCloseable {

    public static final String BREACHED_PASSWORD = "password password";

    private static final String PATH = "/range/";

    private final HttpServer server;
    private final String breachedHash;
    private volatile boolean available = true;

    BreachedPasswordServer() throws IOException, GeneralSecurityException {
        breachedHash = HexFormat.of().withUpperCase().formatHex(
                MessageDigest.getInstance("SHA-1").digest(BREACHED_PASSWORD.getBytes(StandardCharsets.UTF_8)));
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext(PATH, this::respond);
        server.start();
    }

    public String url() {
        return "http://localhost:" + server.getAddress().getPort() + PATH;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    private void respond(HttpExchange exchange) throws IOException {
        try (exchange) {
            String prefix = exchange.getRequestURI().getPath().substring(PATH.length());
            String body = breachedHash.startsWith(prefix) ? breachedHash.substring(prefix.length()) + ":42" : "0:0";
            byte[] bytes = body.getBytes(StandardCharsets.US_ASCII);
            exchange.sendResponseHeaders(available ? 200 : 503, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
