package com.kenanatasoy.charging.adapter.in.grpc;

import com.kenanatasoy.charging.domain.model.*;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.springframework.dao.OptimisticLockingFailureException;

/** Maps domain errors to gRPC status codes (the gRPC counterpart of ApiExceptionHandler). */
final class GrpcErrors {

    private GrpcErrors() {}

    static StatusRuntimeException toStatus(RuntimeException e) {
        Status status;
        if (e instanceof InsufficientBalanceException) {
            status = Status.RESOURCE_EXHAUSTED;          // ~ DIAMETER_CREDIT_LIMIT_REACHED (4012)
        } else if (e instanceof NotFoundException) {
            status = Status.NOT_FOUND;                   // ~ DIAMETER_USER_UNKNOWN (5030)
        } else if (e instanceof DuplicateSessionException) {
            status = Status.ALREADY_EXISTS;
        } else if (e instanceof SessionNotActiveException) {
            status = Status.FAILED_PRECONDITION;
        } else if (e instanceof OptimisticLockingFailureException) {
            status = Status.ABORTED;                     // concurrent update: safe for the client to retry
        } else if (e instanceof IllegalArgumentException || e instanceof NullPointerException) {
            status = Status.INVALID_ARGUMENT;
        } else {
            status = Status.INTERNAL;
            return status.withDescription("internal error").withCause(e).asRuntimeException();
        }
        return status.withDescription(e.getMessage()).withCause(e).asRuntimeException();
    }
}
