package io.github.alukedev.ledger;

import io.github.alukedev.ledger.user.UserRepository;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.UUID;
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
        LoginClient client = new LoginClient(mvc);
        Cookie session = LoginClient.session(client.logIn(email, PASSWORD));
        return new SignedInUser(mvc, session, client.csrf(session));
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

    public SignedInUser enterPasswordAgain() {
        MvcTestResult response =
                post("/sessions/current/reauthentication", "{\"password\": \"%s\"}".formatted(PASSWORD));
        return new SignedInUser(mvc, LoginClient.session(response), csrf);
    }

    public MvcTestResult postWithoutCsrfToken(String path, String json) {
        return mvc.post().uri(path).cookie(session).contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }
}
