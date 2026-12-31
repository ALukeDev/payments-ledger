package io.github.alukedev.ledger.login;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

class PasswordIncorrectException extends ErrorResponseException {

    PasswordIncorrectException() {
        super(HttpStatus.UNPROCESSABLE_CONTENT, problem(), null);
    }

    private static ProblemDetail problem() {
        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, "The password is incorrect.");
        problem.setProperty("code", "password_incorrect");
        return problem;
    }
}
