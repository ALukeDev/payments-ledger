package io.github.alukedev.ledger.login;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

class LoginFailedException extends ErrorResponseException {

    LoginFailedException() {
        super(HttpStatus.UNAUTHORIZED, problem(), null);
    }

    private static ProblemDetail problem() {
        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "The email or password is incorrect.");
        problem.setProperty("code", "login_failed");
        return problem;
    }
}
