package io.github.alukedev.ledger.registration;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

class InvalidRegistrationLinkException extends ErrorResponseException {

    InvalidRegistrationLinkException() {
        super(HttpStatus.GONE, problem(), null);
    }

    private static ProblemDetail problem() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.GONE,
                "This link has been used or has expired. If you have just created your account, log in.");
        problem.setProperty("code", "registration_link_invalid");
        return problem;
    }
}
