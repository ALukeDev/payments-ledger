package io.github.alukedev.ledger.login;

import jakarta.servlet.http.Cookie;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

final class LoginClient {

    private final MockMvcTester mvc;

    LoginClient(MockMvcTester mvc) {
        this.mvc = mvc;
    }

    MvcTestResult logIn(String email, String password, Cookie... cookies) {
        return logIn(email, password, randomIpAddress(), cookies);
    }

    MvcTestResult logIn(String email, String password, String ipAddress, Cookie... cookies) {
        var request = mvc.post().uri("/sessions")
                .with(r -> {
                    r.setRemoteAddr(ipAddress);
                    return r;
                })
                .header("User-Agent", "Test browser")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password));
        if (cookies.length > 0) {
            request.cookie(cookies);
        }
        return request.exchange();
    }

    MvcTestResult me(Cookie session) {
        return mvc.get().uri("/users/me").cookie(session).exchange();
    }

    MvcTestResult logOutEverywhere(Cookie session) {
        Cookie csrf = me(session).getResponse().getCookie("XSRF-TOKEN");
        return mvc.method(HttpMethod.DELETE).uri("/sessions")
                .header("X-XSRF-TOKEN", csrf.getValue())
                .cookie(session, csrf)
                .exchange();
    }

    static Cookie session(MvcTestResult response) {
        return response.getResponse().getCookie(LoginCookie.SESSION.name());
    }

    static Cookie device(MvcTestResult response) {
        return response.getResponse().getCookie(LoginCookie.DEVICE.name());
    }

    static String randomIpAddress() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return "10.%d.%d.%d".formatted(random.nextInt(256), random.nextInt(256), random.nextInt(256));
    }
}
