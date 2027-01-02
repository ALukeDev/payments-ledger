package io.github.alukedev.ledger.demo;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

class DemoFullException extends ErrorResponseException {

    DemoFullException() {
        super(HttpStatus.CONFLICT, problem(), null);
    }

    private static ProblemDetail problem() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, "The demo has no room for more users until it is next cleared.");
        problem.setProperty("code", "demo_full");
        return problem;
    }
}
