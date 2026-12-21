package io.github.alukedev.ledger.passwordreset;

import io.github.alukedev.ledger.security.ClientDetails;
import io.github.alukedev.ledger.security.SecretToken;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PasswordResetController {

    private final PasswordResetService resets;

    PasswordResetController(PasswordResetService resets) {
        this.resets = resets;
    }

    @PostMapping("/password-resets")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void start(@Valid @RequestBody StartResetRequest body, HttpServletRequest request) {
        resets.start(body.email(), request.getRemoteAddr());
    }

    @PostMapping("/password-resets/complete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void complete(@Valid @RequestBody CompleteResetRequest body, HttpServletRequest request) {
        resets.complete(new SecretToken(body.token()), body.password(), ClientDetails.of(request));
    }

    record StartResetRequest(@NotBlank @Email @Size(max = 254) String email) {
    }

    record CompleteResetRequest(
            @NotBlank @Size(max = 100) String token, @NotBlank @Size(min = 15, max = 128) String password) {
    }
}
