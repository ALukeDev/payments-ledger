package io.github.alukedev.ledger.login;

import io.github.alukedev.ledger.security.CurrentSession;
import io.github.alukedev.ledger.security.SecretToken;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class LoginController {

    private final LoginService logins;
    private final LoginProperties properties;

    LoginController(LoginService logins, LoginProperties properties) {
        this.logins = logins;
        this.properties = properties;
    }

    @PostMapping("/sessions")
    ResponseEntity<Void> logIn(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
        SecretToken token = logins.logIn(body.email(), body.password(), ClientDetails.of(request));
        return withCookie(SessionCookie.create(token, properties.sessionLifetime()));
    }

    @DeleteMapping("/sessions/current")
    ResponseEntity<Void> logOut(@AuthenticationPrincipal CurrentSession session, HttpServletRequest request) {
        logins.logOut(session, ClientDetails.of(request));
        return withCookie(SessionCookie.clear());
    }

    @DeleteMapping("/sessions")
    ResponseEntity<Void> logOutEverywhere(
            @AuthenticationPrincipal CurrentSession session, HttpServletRequest request) {
        logins.logOutEverywhere(session, ClientDetails.of(request));
        return withCookie(SessionCookie.clear());
    }

    private static ResponseEntity<Void> withCookie(String cookie) {
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie).build();
    }

    record LoginRequest(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 128) String password) {
    }
}
