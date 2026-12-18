package io.github.alukedev.ledger.transfer;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

final class TransferProblems {

    private TransferProblems() {
    }

    static ProblemDetail insufficientFunds() {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, "insufficient_funds", "The account does not have enough money.");
    }

    static ErrorResponseException keyReused() {
        return new ErrorResponseException(HttpStatus.UNPROCESSABLE_CONTENT, problem(HttpStatus.UNPROCESSABLE_CONTENT,
                "idempotency_key_reused", "This idempotency key was already used for a different request."), null);
    }

    static ErrorResponseException sameAccount() {
        return new ErrorResponseException(HttpStatus.BAD_REQUEST, problem(HttpStatus.BAD_REQUEST,
                "same_account", "The sending and receiving accounts must be different."), null);
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }
}
