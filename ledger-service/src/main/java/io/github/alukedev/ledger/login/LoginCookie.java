package io.github.alukedev.ledger.login;

import io.github.alukedev.ledger.security.SecretToken;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Optional;
import org.springframework.http.ResponseCookie;
import org.springframework.web.util.WebUtils;

record LoginCookie(String name) {

    static final LoginCookie SESSION = new LoginCookie("__Host-session");
    static final LoginCookie DEVICE = new LoginCookie("__Host-device");

    Optional<SecretToken> read(HttpServletRequest request) {
        Cookie cookie = WebUtils.getCookie(request, name);
        return Optional.ofNullable(cookie).map(Cookie::getValue).map(SecretToken::new);
    }

    String create(SecretToken token, Duration lifetime) {
        return cookie(token.value(), lifetime);
    }

    String clear() {
        return cookie("", Duration.ZERO);
    }

    private String cookie(String value, Duration maxAge) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path("/")
                .maxAge(maxAge)
                .build()
                .toString();
    }
}
