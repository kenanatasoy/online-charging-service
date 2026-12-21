package com.kenanatasoy.charging.adapter.in.grpc;

import com.kenanatasoy.charging.adapter.out.feed.InMemoryUsageFeed;
import com.kenanatasoy.charging.application.port.out.AccountRepository;
import com.kenanatasoy.charging.application.port.out.SessionRepository;
import com.kenanatasoy.charging.domain.model.*;
import com.kenanatasoy.charging.domain.service.CreditControlService;
import com.kenanatasoy.charging.grpc.v1.*;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Exercises the gRPC adapter over a real in-process gRPC channel, with the domain running on in-memory fakes. */
class CreditControlGrpcServiceTest {

    private final Map<String, Account> accounts = new ConcurrentHashMap<>();
    private final Map<String, ChargingSession> sessions = new ConcurrentHashMap<>();
    private final InMemoryUsageFeed feed = new InMemoryUsageFeed();

    private Server server;
    private ManagedChannel channel;
    private CreditControlGrpc.CreditControlBlockingStub blocking;
    private CreditControlGrpc.CreditControlStub async;

    @BeforeEach
    void setUp() throws Exception {
        AccountRepository accountRepo = new AccountRepository() {
            public Optional<Account> findById(AccountId id) { return Optional.ofNullable(accounts.get(id.value())); }
            public void save(Account a) { accounts.put(a.id().value(), a); }
        };
        SessionRepository sessionRepo = new SessionRepository() {
            public Optional<ChargingSession> findById(SessionId id) { return Optional.ofNullable(sessions.get(id.value())); }
            public boolean exists(SessionId id) { return sessions.containsKey(id.value()); }
            public void save(ChargingSession s) { sessions.put(s.id().value(), s); }
        };
        Clock clock = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC);
        var useCase = new CreditControlService(accountRepo, sessionRepo, feed, clock);
        accounts.put("905551112233", new Account(new AccountId("905551112233"), 1000, 0));

        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name).directExecutor()
                .addService(new CreditControlGrpcService(useCase, feed)).build().start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
        blocking = CreditControlGrpc.newBlockingStub(channel);
        async = CreditControlGrpc.newStub(channel);
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
    }

    @Test
    void fullSessionLifecycle() {
        Grant first = blocking.initial(InitialRequest.newBuilder()
                .setSessionId("g-1").setAccountId("905551112233").setRequestedUnits(100).build());
        assertThat(first.getGrantedUnits()).isEqualTo(100);
        assertThat(first.getRemainingBalance()).isEqualTo(900);

        Grant second = blocking.update(UpdateRequest.newBuilder()
                .setSessionId("g-1").setUsedUnits(60).setRequestedUnits(100).build());
        assertThat(second.getGrantedUnits()).isEqualTo(100);
        assertThat(second.getRemainingBalance()).isEqualTo(840);

        blocking.terminate(TerminateRequest.newBuilder().setSessionId("g-1").setUsedUnits(40).build());
        assertThat(accounts.get("905551112233").balance()).isEqualTo(900);
    }

    @Test
    void domainErrorsMapToGrpcStatusCodes() {
        assertStatus(() -> blocking.initial(InitialRequest.newBuilder()
                .setSessionId("g-2").setAccountId("unknown").setRequestedUnits(10).build()), Status.Code.NOT_FOUND);

        blocking.initial(InitialRequest.newBuilder()
                .setSessionId("g-3").setAccountId("905551112233").setRequestedUnits(1000).build());
        assertStatus(() -> blocking.initial(InitialRequest.newBuilder()
                .setSessionId("g-4").setAccountId("905551112233").setRequestedUnits(1).build()), Status.Code.RESOURCE_EXHAUSTED);
        assertStatus(() -> blocking.initial(InitialRequest.newBuilder()
                .setSessionId("g-3").setAccountId("905551112233").setRequestedUnits(1).build()), Status.Code.ALREADY_EXISTS);

        blocking.terminate(TerminateRequest.newBuilder().setSessionId("g-3").setUsedUnits(0).build());
        assertStatus(() -> blocking.update(UpdateRequest.newBuilder()
                .setSessionId("g-3").setUsedUnits(0).setRequestedUnits(1).build()), Status.Code.FAILED_PRECONDITION);

        assertStatus(() -> blocking.initial(InitialRequest.newBuilder()
                .setSessionId("").setAccountId("905551112233").setRequestedUnits(1).build()), Status.Code.INVALID_ARGUMENT);
        assertStatus(() -> blocking.initial(InitialRequest.newBuilder()
                .setSessionId("g-5").setAccountId("905551112233").setRequestedUnits(0).build()), Status.Code.INVALID_ARGUMENT);
    }

    @Test
    void watchUsageStreamsEventsOfTheWatchedAccountOnly() {
        accounts.put("other", new Account(new AccountId("other"), 50, 0));
        BlockingQueue<UsageNotification> received = new LinkedBlockingQueue<>();
        async.watchUsage(WatchUsageRequest.newBuilder().setAccountId("905551112233").build(), collector(received));

        blocking.initial(InitialRequest.newBuilder().setSessionId("w-1").setAccountId("905551112233").setRequestedUnits(10).build());
        blocking.initial(InitialRequest.newBuilder().setSessionId("w-2").setAccountId("other").setRequestedUnits(10).build());
        blocking.terminate(TerminateRequest.newBuilder().setSessionId("w-1").setUsedUnits(7).build());

        // directExecutor: events are delivered synchronously on the calling thread
        List<UsageNotification> events = new ArrayList<>(received);
        assertThat(events).extracting(UsageNotification::getType)
                .containsExactly(UsageNotification.Type.SESSION_STARTED, UsageNotification.Type.SESSION_TERMINATED);
        assertThat(events.get(1).getUsedUnits()).isEqualTo(7);
        assertThat(events).allMatch(e -> e.getAccountId().equals("905551112233"));
    }

    @Test
    void watchUsageRequiresAccountId() {
        CompletableFuture<Throwable> error = new CompletableFuture<>();
        async.watchUsage(WatchUsageRequest.getDefaultInstance(), new StreamObserver<>() {
            public void onNext(UsageNotification value) {}
            public void onError(Throwable t) { error.complete(t); }
            public void onCompleted() {}
        });
        assertThat(Status.fromThrowable(error.join()).getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT);
    }

    private static void assertStatus(Runnable call, Status.Code expected) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(StatusRuntimeException.class,
                e -> assertThat(e.getStatus().getCode()).isEqualTo(expected));
    }

    private static StreamObserver<UsageNotification> collector(BlockingQueue<UsageNotification> sink) {
        return new StreamObserver<>() {
            public void onNext(UsageNotification value) { sink.add(value); }
            public void onError(Throwable t) {}
            public void onCompleted() {}
        };
    }
}
