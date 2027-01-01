package io.github.alukedev.ledger.transfer;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

class AccountBusyException extends ErrorResponseException {

    private static final String RETRY_AFTER_SECONDS = "1";

    AccountBusyException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, problem(), null);
        getHeaders().set(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS);
    }

    private static ProblemDetail problem() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "Too many payments are using this account. Try again shortly.");
        problem.setProperty("code", "account_busy");
        return problem;
    }
}
