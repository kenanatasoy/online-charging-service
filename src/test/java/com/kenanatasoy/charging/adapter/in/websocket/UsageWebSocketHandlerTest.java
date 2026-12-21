package com.kenanatasoy.charging.adapter.in.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenanatasoy.charging.adapter.out.feed.InMemoryUsageFeed;
import com.kenanatasoy.charging.domain.model.UsageEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.net.URI;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class UsageWebSocketHandlerTest {

    private final InMemoryUsageFeed feed = new InMemoryUsageFeed();
    private final ObjectMapper json = new ObjectMapper();
    private final UsageWebSocketHandler handler = new UsageWebSocketHandler(feed, json);

    @Test
    void pushesEventsOfTheRequestedAccountAsJson() throws Exception {
        WebSocketSession session = session("ws-1", "ws://localhost/ws/usage?accountId=905551112233");
        handler.afterConnectionEstablished(session);

        feed.publish(new UsageEvent(UsageEvent.Type.SESSION_UPDATED, "s-1", "905551112233", 100, 60,
                Instant.parse("2026-12-21T10:00:00Z")));
        feed.publish(new UsageEvent(UsageEvent.Type.SESSION_STARTED, "s-2", "someone-else", 10, 0, Instant.EPOCH));

        ArgumentCaptor<TextMessage> sent = ArgumentCaptor.forClass(TextMessage.class);
        verify(session, times(1)).sendMessage(sent.capture());
        JsonNode body = json.readTree(sent.getValue().getPayload());
        assertThat(body.get("type").asText()).isEqualTo("SESSION_UPDATED");
        assertThat(body.get("usedUnits").asLong()).isEqualTo(60);
        assertThat(body.get("occurredAt").asText()).isEqualTo("2026-12-21T10:00:00Z");
    }

    @Test
    void unsubscribesWhenTheConnectionCloses() throws Exception {
        WebSocketSession session = session("ws-2", "ws://localhost/ws/usage?accountId=905551112233");
        handler.afterConnectionEstablished(session);
        assertThat(handler.openSubscriptions()).isEqualTo(1);

        handler.afterConnectionClosed(session, CloseStatus.NORMAL);
        feed.publish(new UsageEvent(UsageEvent.Type.SESSION_STARTED, "s-1", "905551112233", 10, 0, Instant.EPOCH));

        assertThat(handler.openSubscriptions()).isZero();
        verify(session, never()).sendMessage(any());
    }

    @Test
    void rejectsConnectionsWithoutAccountId() throws Exception {
        WebSocketSession session = session("ws-3", "ws://localhost/ws/usage");
        handler.afterConnectionEstablished(session);

        verify(session).close(argThat(status -> status.getCode() == CloseStatus.BAD_DATA.getCode()));
        assertThat(handler.openSubscriptions()).isZero();
    }

    private static WebSocketSession session(String id, String uri) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.getUri()).thenReturn(URI.create(uri));
        when(session.isOpen()).thenReturn(true);
        return session;
    }
}
