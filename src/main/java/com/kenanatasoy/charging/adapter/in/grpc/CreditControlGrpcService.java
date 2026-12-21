package com.kenanatasoy.charging.adapter.in.grpc;

import com.kenanatasoy.charging.application.port.in.CreditControlUseCase;
import com.kenanatasoy.charging.application.port.in.UsageFeed;
import com.kenanatasoy.charging.domain.model.UsageEvent;
import com.kenanatasoy.charging.grpc.v1.*;
import io.grpc.Status;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;

import java.util.function.Supplier;

/** gRPC adapter: the same credit-control use case as the REST API, plus a server-streaming usage feed. */
@GrpcService
public class CreditControlGrpcService extends CreditControlGrpc.CreditControlImplBase {

    private final CreditControlUseCase useCase;
    private final UsageFeed feed;

    public CreditControlGrpcService(CreditControlUseCase useCase, UsageFeed feed) {
        this.useCase = useCase;
        this.feed = feed;
    }

    @Override
    public void initial(InitialRequest request, StreamObserver<Grant> response) {
        unary(response, () -> toProto(useCase.initial(
                request.getSessionId(), request.getAccountId(), request.getRequestedUnits())));
    }

    @Override
    public void update(UpdateRequest request, StreamObserver<Grant> response) {
        unary(response, () -> toProto(useCase.update(
                request.getSessionId(), request.getUsedUnits(), request.getRequestedUnits())));
    }

    @Override
    public void terminate(TerminateRequest request, StreamObserver<TerminateResponse> response) {
        unary(response, () -> {
            useCase.terminate(request.getSessionId(), request.getUsedUnits());
            return TerminateResponse.getDefaultInstance();
        });
    }

    @Override
    public void watchUsage(WatchUsageRequest request, StreamObserver<UsageNotification> response) {
        if (request.getAccountId().isBlank()) {
            response.onError(Status.INVALID_ARGUMENT.withDescription("account_id is required").asRuntimeException());
            return;
        }
        ServerCallStreamObserver<UsageNotification> call = (ServerCallStreamObserver<UsageNotification>) response;
        UsageFeed.Subscription subscription = feed.subscribe(request.getAccountId(), event -> {
            // StreamObserver is not thread-safe; events may arrive from several request threads at once.
            synchronized (call) {
                if (!call.isCancelled()) call.onNext(toProto(event));
            }
        });
        call.setOnCancelHandler(subscription::close);
    }

    private static <T> void unary(StreamObserver<T> response, Supplier<T> action) {
        T result;
        try {
            result = action.get();
        } catch (RuntimeException e) {
            response.onError(GrpcErrors.toStatus(e));
            return;
        }
        response.onNext(result);
        response.onCompleted();
    }

    private static Grant toProto(CreditControlUseCase.Grant g) {
        return Grant.newBuilder()
                .setSessionId(g.sessionId())
                .setGrantedUnits(g.grantedUnits())
                .setRemainingBalance(g.remainingBalance())
                .build();
    }

    static UsageNotification toProto(UsageEvent e) {
        return UsageNotification.newBuilder()
                .setType(UsageNotification.Type.valueOf(e.type().name()))
                .setSessionId(e.sessionId())
                .setAccountId(e.accountId())
                .setGrantedUnits(e.grantedUnits())
                .setUsedUnits(e.usedUnits())
                .setOccurredAtEpochMs(e.occurredAt().toEpochMilli())
                .build();
    }
}
