package com.kenanatasoy.charging.adapter.in.web;

import com.kenanatasoy.charging.domain.model.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps domain errors to RFC 7807 problem responses (roughly mirroring Diameter result codes). */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(InsufficientBalanceException.class)
    ProblemDetail creditLimitReached(InsufficientBalanceException e) {
        return problem(HttpStatus.PAYMENT_REQUIRED, "CREDIT_LIMIT_REACHED", e.getMessage()); // ~ DIAMETER_CREDIT_LIMIT_REACHED (4012)
    }

    @ExceptionHandler(NotFoundException.class)
    ProblemDetail notFound(NotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "NOT_FOUND", e.getMessage()); // ~ DIAMETER_USER_UNKNOWN (5030)
    }

    @ExceptionHandler({SessionNotActiveException.class, DuplicateSessionException.class,
            ObjectOptimisticLockingFailureException.class})
    ProblemDetail conflict(RuntimeException e) {
        return problem(HttpStatus.CONFLICT, "CONFLICT", e.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail badRequest(IllegalArgumentException e) {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", e.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setTitle(code);
        return pd;
    }
}
