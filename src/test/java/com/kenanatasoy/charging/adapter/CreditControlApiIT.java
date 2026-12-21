package com.kenanatasoy.charging.adapter;

import com.kenanatasoy.charging.grpc.v1.*;
import io.grpc.ManagedChannel;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** End-to-end through REST, gRPC, WebSocket, PostgreSQL and Kafka using Testcontainers (requires Docker). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "grpc.server.port=-1",
        "grpc.server.in-process-name=it"
})
@AutoConfigureMockMvc
@Testcontainers
class CreditControlApiIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.1"));

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @LocalServerPort
    int port;

    @Test
    void fullSessionLifecycle() throws Exception {
        mvc.perform(post("/api/v1/sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"it-1","accountId":"905551112233","requestedUnits":100}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.grantedUnits").value(100))
                .andExpect(jsonPath("$.remainingBalance").value(900));

        mvc.perform(put("/api/v1/sessions/it-1").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"usedUnits":60,"requestedUnits":100}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grantedUnits").value(100));

        mvc.perform(post("/api/v1/sessions/it-1/terminate").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"usedUnits":40}"""))
                .andExpect(status().isNoContent());

        mvc.perform(put("/api/v1/sessions/it-1").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"usedUnits":0,"requestedUnits":10}"""))
                .andExpect(status().isConflict());
    }

    @Test
    void unknownAccountReturns404() throws Exception {
        mvc.perform(post("/api/v1/sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"it-2","accountId":"unknown","requestedUnits":10}"""))
                .andExpect(status().isNotFound());
    }

    @Test
    void grpcSessionIsPersistedAndStreamedToWatchers() throws Exception {
        jdbc.update("INSERT INTO account (id, balance, reserved) VALUES ('grpc-acc', 500, 0)");
        ManagedChannel channel = InProcessChannelBuilder.forName("it").usePlaintext().build();
        try {
            BlockingQueue<UsageNotification> stream = new LinkedBlockingQueue<>();
            CreditControlGrpc.newStub(channel).watchUsage(
                    WatchUsageRequest.newBuilder().setAccountId("grpc-acc").build(), collect(stream));
            var stub = CreditControlGrpc.newBlockingStub(channel);
            // The stream subscription is registered asynchronously; wait until a fresh call is observed.
            await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
                stub.initial(InitialRequest.newBuilder().setSessionId("probe-" + System.nanoTime())
                        .setAccountId("grpc-acc").setRequestedUnits(1).build());
                assertThat(stream).isNotEmpty();
            });
            stream.clear();

            Grant grant = stub.initial(InitialRequest.newBuilder()
                    .setSessionId("grpc-1").setAccountId("grpc-acc").setRequestedUnits(50).build());
            stub.terminate(TerminateRequest.newBuilder().setSessionId("grpc-1").setUsedUnits(20).build());

            assertThat(grant.getGrantedUnits()).isEqualTo(50);
            UsageNotification started = nextFor(stream, "grpc-1");
            UsageNotification terminated = nextFor(stream, "grpc-1");
            assertThat(started.getType()).isEqualTo(UsageNotification.Type.SESSION_STARTED);
            assertThat(terminated.getType()).isEqualTo(UsageNotification.Type.SESSION_TERMINATED);
            assertThat(terminated.getUsedUnits()).isEqualTo(20);
            assertThat(jdbc.queryForObject("SELECT status FROM charging_session WHERE id = 'grpc-1'", String.class))
                    .isEqualTo("TERMINATED");
        } finally {
            channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void webSocketClientReceivesCommittedUsageEvents() throws Exception {
        jdbc.update("INSERT INTO account (id, balance, reserved) VALUES ('ws-acc', 300, 0)");
        BlockingQueue<String> messages = new LinkedBlockingQueue<>();
        WebSocketSession ws = new StandardWebSocketClient().execute(new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession session, TextMessage message) {
                messages.add(message.getPayload());
            }
        }, "ws://localhost:" + port + "/ws/usage?accountId=ws-acc").get(10, TimeUnit.SECONDS);
        try {
            mvc.perform(post("/api/v1/sessions").contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"sessionId":"ws-1","accountId":"ws-acc","requestedUnits":30}"""))
                    .andExpect(status().isCreated());
            // A failed request for another account produces no message on this connection.
            mvc.perform(post("/api/v1/sessions").contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"sessionId":"ws-2","accountId":"unknown","requestedUnits":30}"""))
                    .andExpect(status().isNotFound());

            String first = messages.poll(10, TimeUnit.SECONDS);
            assertThat(first).isNotNull().contains("\"type\":\"SESSION_STARTED\"").contains("\"sessionId\":\"ws-1\"");
            assertThat(messages.poll(500, TimeUnit.MILLISECONDS)).isNull();
        } finally {
            ws.close();
        }
    }

    /** Next event of the given session, skipping late events of the readiness probes. */
    private static UsageNotification nextFor(BlockingQueue<UsageNotification> stream, String sessionId)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            UsageNotification n = stream.poll(500, TimeUnit.MILLISECONDS);
            if (n != null && n.getSessionId().equals(sessionId)) return n;
        }
        throw new AssertionError("no usage event for session " + sessionId);
    }

    private static StreamObserver<UsageNotification> collect(BlockingQueue<UsageNotification> sink) {
        return new StreamObserver<>() {
            public void onNext(UsageNotification value) { sink.add(value); }
            public void onError(Throwable t) {}
            public void onCompleted() {}
        };
    }
}
