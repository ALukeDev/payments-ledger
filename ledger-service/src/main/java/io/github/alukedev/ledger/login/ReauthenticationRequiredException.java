package io.github.alukedev.ledger.login;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

class ReauthenticationRequiredException extends ErrorResponseException {

    ReauthenticationRequiredException() {
        super(HttpStatus.FORBIDDEN, problem(), null);
    }

    private static ProblemDetail problem() {
        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Enter your password again to continue.");
        problem.setProperty("code", "reauthentication_required");
        return problem;
    }
}
