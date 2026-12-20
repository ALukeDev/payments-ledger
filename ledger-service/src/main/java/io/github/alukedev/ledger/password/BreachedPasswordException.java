package io.github.alukedev.ledger.password;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class BreachedPasswordException extends ErrorResponseException {

    BreachedPasswordException() {
        super(HttpStatus.UNPROCESSABLE_CONTENT, problem(), null);
    }

    private static ProblemDetail problem() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT,
                "This password has appeared in a data breach. Choose a different one.");
        problem.setProperty("code", "password_breached");
        return problem;
    }
}
