package io.github.alukedev.ledger.registration;

import io.github.alukedev.ledger.security.SecretToken;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnBooleanProperty(name = "ledger.demo.enabled", havingValue = false, matchIfMissing = true)
class RegistrationController {

    private final RegistrationService registrations;

    RegistrationController(RegistrationService registrations) {
        this.registrations = registrations;
    }

    @PostMapping("/registrations")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void start(@Valid @RequestBody StartRegistrationRequest body, HttpServletRequest request) {
        registrations.start(body.email(), request.getRemoteAddr());
    }

    @PostMapping("/registrations/complete")
    @ResponseStatus(HttpStatus.CREATED)
    void complete(@Valid @RequestBody CompleteRegistrationRequest request) {
        registrations.complete(new SecretToken(request.token()), request.name().strip(), request.password());
    }

    record StartRegistrationRequest(@NotBlank @Email @Size(max = 254) String email) {
    }

    record CompleteRegistrationRequest(
            @NotBlank @Size(max = 100) String token,
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(min = 15, max = 128) String password) {
    }
}
