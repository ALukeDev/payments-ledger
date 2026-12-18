package io.github.alukedev.ledger;

import io.github.alukedev.ledger.user.UserRepository;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

public final class SignedInUser {

    private static final String PASSWORD = "seven quiet otters paint";

    private final MockMvcTester mvc;
    private final Cookie session;
    private final Cookie csrf;

    private SignedInUser(MockMvcTester mvc, Cookie session, Cookie csrf) {
        this.mvc = mvc;
        this.session = session;
        this.csrf = csrf;
    }

    public static SignedInUser create(MockMvcTester mvc, UserRepository users, PasswordEncoder passwordEncoder) {
        String email = "user-" + UUID.randomUUID() + "@example.com";
        users.createUnlessRegistered(email, "Test user", passwordEncoder.encode(PASSWORD), Instant.now());
        ThreadLocalRandom random = ThreadLocalRandom.current();
        String ipAddress = "10.%d.%d.%d".formatted(random.nextInt(256), random.nextInt(256), random.nextInt(256));
        MvcTestResult login = mvc.post().uri("/sessions")
                .with(request -> {
                    request.setRemoteAddr(ipAddress);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, PASSWORD))
                .exchange();
        Cookie session = login.getResponse().getCookie("__Host-session");
        Cookie csrf = mvc.get().uri("/users/me").cookie(session).exchange().getResponse().getCookie("XSRF-TOKEN");
        return new SignedInUser(mvc, session, csrf);
    }

    public MvcTestResult get(String path) {
        return mvc.get().uri(path).cookie(session).exchange();
    }

    public MvcTestResult post(String path, String json) {
        return mvc.post().uri(path)
                .cookie(session, csrf)
                .header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .exchange();
    }

    public MvcTestResult post(String path, String json, String headerName, String headerValue) {
        return mvc.post().uri(path)
                .cookie(session, csrf)
                .header("X-XSRF-TOKEN", csrf.getValue())
                .header(headerName, headerValue)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .exchange();
    }

    public MvcTestResult postWithoutCsrfToken(String path, String json) {
        return mvc.post().uri(path).cookie(session).contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }
}
