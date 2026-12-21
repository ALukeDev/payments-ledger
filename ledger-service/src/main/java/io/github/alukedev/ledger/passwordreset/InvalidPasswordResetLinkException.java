package io.github.alukedev.ledger.passwordreset;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

class InvalidPasswordResetLinkException extends ErrorResponseException {

    InvalidPasswordResetLinkException() {
        super(HttpStatus.GONE, problem(), null);
    }

    private static ProblemDetail problem() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.GONE,
                "This link has been used or has expired. Ask for a new one.");
        problem.setProperty("code", "password_reset_link_invalid");
        return problem;
    }
}
