package io.github.alukedev.ledger.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.alukedev.ledger.ContainersTestConfiguration;
import io.github.alukedev.ledger.user.UserRepository;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.client.RestClient;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
@Import(ContainersTestConfiguration.class)
class ServedPathsTest {

    private static final String PASSWORD = "seven quiet otters paint";

    @LocalServerPort
    private int port;

    @LocalManagementPort
    private int managementPort;

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private RestClient http;

    @BeforeEach
    void createClient() {
        http = RestClient.builder().defaultStatusHandler(status -> true, (request, response) -> { }).build();
    }

    @Test
    void apiIsServedUnderApiOnly() {
        assertThat(status(port, "/api/accounts")).isEqualTo(401);
        assertThat(status(port, "/accounts")).isEqualTo(404);
    }

    @Test
    void healthIsServedOnTheManagementPortOnly() {
        assertThat(status(managementPort, "/actuator/health")).isEqualTo(200);
        assertThat(status(managementPort, "/actuator/health/liveness")).isEqualTo(200);
        assertThat(status(managementPort, "/actuator/metrics")).isEqualTo(401);
        assertThat(status(port, "/api/actuator/health")).isNotEqualTo(200);
        assertThat(status(port, "/actuator/health")).isEqualTo(404);
    }

    @Test
    void pagesOutsideApiCanReadTheCsrfCookieAndFollowLocation() {
        String email = UUID.randomUUID() + "@example.com";
        users.createUnlessRegistered(email, "Alice", passwordEncoder.encode(PASSWORD), Instant.now());
        List<String> cookies = send(HttpMethod.POST, "/api/sessions",
                "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, PASSWORD), new HttpHeaders())
                .getHeaders().get(HttpHeaders.SET_COOKIE);
        HttpHeaders session = new HttpHeaders();
        session.add(HttpHeaders.COOKIE, nameAndValue(cookies, "__Host-session"));

        List<String> csrfCookies = send(HttpMethod.GET, "/api/users/me", null, session)
                .getHeaders().get(HttpHeaders.SET_COOKIE);
        assertThat(csrfCookies).singleElement().asString().startsWith("XSRF-TOKEN=").endsWith("; Path=/");

        String csrf = nameAndValue(csrfCookies, "XSRF-TOKEN");
        session.set(HttpHeaders.COOKIE, session.getFirst(HttpHeaders.COOKIE) + "; " + csrf);
        session.set("X-XSRF-TOKEN", csrf.substring("XSRF-TOKEN=".length()));
        URI location = send(HttpMethod.POST, "/api/accounts", "{\"type\": \"current\"}", session)
                .getHeaders().getLocation();

        assertThat(location).asString().startsWith("/api/accounts/");
        assertThat(send(HttpMethod.GET, location.toString(), null, session).getStatusCode().value()).isEqualTo(200);
    }

    private int status(int onPort, String path) {
        return http.get().uri("http://localhost:" + onPort + path).retrieve().toBodilessEntity()
                .getStatusCode().value();
    }

    private ResponseEntity<String> send(HttpMethod method, String path, String json, HttpHeaders headers) {
        var request = http.method(method).uri("http://localhost:" + port + path)
                .headers(all -> all.addAll(headers));
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).body(json);
        }
        return request.retrieve().toEntity(String.class);
    }

    private static String nameAndValue(List<String> cookies, String name) {
        return cookies.stream().filter(cookie -> cookie.startsWith(name + "=")).findFirst().orElseThrow()
                .split(";", 2)[0];
    }
}
