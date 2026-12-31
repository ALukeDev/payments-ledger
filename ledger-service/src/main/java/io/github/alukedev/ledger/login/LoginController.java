package io.github.alukedev.ledger.login;

import io.github.alukedev.ledger.login.LoginService.LoginResult;
import io.github.alukedev.ledger.login.LoginService.ReplacedSession;
import io.github.alukedev.ledger.security.ClientDetails;
import io.github.alukedev.ledger.security.CurrentSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class LoginController {

    private final LoginService logins;
    private final LoginProperties properties;
    private final CsrfTokenRepository csrfTokens;

    LoginController(LoginService logins, LoginProperties properties, CsrfTokenRepository csrfTokens) {
        this.logins = logins;
        this.properties = properties;
        this.csrfTokens = csrfTokens;
    }

    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logIn(@Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        LoginResult result = logins.logIn(
                body.email(), body.password(), LoginCookie.DEVICE.read(request), ClientDetails.of(request));
        response.addHeader(
                HttpHeaders.SET_COOKIE, LoginCookie.SESSION.create(result.session(), properties.sessionLifetime()));
        result.newDevice().ifPresent(device -> response.addHeader(
                HttpHeaders.SET_COOKIE, LoginCookie.DEVICE.create(device, properties.deviceLifetime())));
        csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
    }

    @PostMapping("/sessions/current/reauthentication")
    ResponseEntity<Void> reauthenticate(
            @AuthenticationPrincipal CurrentSession session,
            @Valid @RequestBody ReauthenticationRequest body,
            HttpServletRequest request) {
        ReplacedSession replaced = logins.reauthenticate(
                session, body.password(), LoginCookie.DEVICE.read(request), ClientDetails.of(request));
        Duration remaining = Duration.between(Instant.now(), replaced.expiresAt());
        return withCookie(LoginCookie.SESSION.create(replaced.token(), remaining));
    }

    @DeleteMapping("/sessions/current")
    ResponseEntity<Void> logOut(@AuthenticationPrincipal CurrentSession session, HttpServletRequest request) {
        logins.logOut(session, ClientDetails.of(request));
        return withCookie(LoginCookie.SESSION.clear());
    }

    @DeleteMapping("/sessions")
    ResponseEntity<Void> logOutEverywhere(
            @AuthenticationPrincipal CurrentSession session, HttpServletRequest request) {
        logins.logOutEverywhere(session, ClientDetails.of(request));
        return withCookie(LoginCookie.SESSION.clear());
    }

    private static ResponseEntity<Void> withCookie(String cookie) {
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie).build();
    }

    record LoginRequest(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 128) String password) {
    }

    record ReauthenticationRequest(@NotBlank @Size(max = 128) String password) {
    }
}
