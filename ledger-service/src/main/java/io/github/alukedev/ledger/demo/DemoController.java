package io.github.alukedev.ledger.demo;

import io.github.alukedev.ledger.login.SignIn;
import io.github.alukedev.ledger.security.ClientDetails;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnBooleanProperty("ledger.demo.enabled")
class DemoController {

    private final DemoService demo;
    private final SignIn signIn;

    DemoController(DemoService demo, SignIn signIn) {
        this.demo = demo;
        this.signIn = signIn;
    }

    @PostMapping(path = "/demo-users", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void start(HttpServletRequest request, HttpServletResponse response) {
        signIn.addCookies(demo.start(ClientDetails.of(request)), request, response);
    }
}
