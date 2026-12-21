package io.github.alukedev.ledger;

import jakarta.servlet.http.Cookie;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

public final class LoginClient {

    private final MockMvcTester mvc;
    private final Supplier<String> ipAddress;

    public LoginClient(MockMvcTester mvc) {
        this(mvc, LoginClient::randomIpAddress);
    }

    public LoginClient(MockMvcTester mvc, String ipAddress) {
        this(mvc, () -> ipAddress);
    }

    private LoginClient(MockMvcTester mvc, Supplier<String> ipAddress) {
        this.mvc = mvc;
        this.ipAddress = ipAddress;
    }

    public MvcTestResult logIn(String email, String password, Cookie... cookies) {
        return logIn(email, password, ipAddress.get(), cookies);
    }

    public MvcTestResult logIn(String email, String password, String fromIpAddress, Cookie... cookies) {
        var request = mvc.post().uri("/sessions")
                .with(r -> {
                    r.setRemoteAddr(fromIpAddress);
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

    public MvcTestResult me(Cookie session) {
        return mvc.get().uri("/users/me").cookie(session).exchange();
    }

    public Cookie csrf(Cookie session) {
        return me(session).getResponse().getCookie("XSRF-TOKEN");
    }

    public MvcTestResult logOut(Cookie session) {
        return delete("/sessions/current", session);
    }

    public MvcTestResult logOutEverywhere(Cookie session) {
        return delete("/sessions", session);
    }

    private MvcTestResult delete(String path, Cookie session) {
        Cookie csrf = csrf(session);
        String from = ipAddress.get();
        return mvc.method(HttpMethod.DELETE).uri(path)
                .with(r -> {
                    r.setRemoteAddr(from);
                    return r;
                })
                .header("User-Agent", "Test browser")
                .header("X-XSRF-TOKEN", csrf.getValue())
                .cookie(session, csrf)
                .exchange();
    }

    public static Cookie session(MvcTestResult response) {
        return response.getResponse().getCookie("__Host-session");
    }

    public static Cookie device(MvcTestResult response) {
        return response.getResponse().getCookie("__Host-device");
    }

    public static String randomIpAddress() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return "10.%d.%d.%d".formatted(random.nextInt(256), random.nextInt(256), random.nextInt(256));
    }
}
