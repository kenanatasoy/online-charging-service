package com.kenanatasoy.charging.adapter.in.websocket;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenanatasoy.charging.application.port.in.UsageFeed;
import com.kenanatasoy.charging.domain.model.UsageEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pushes an account's committed usage events to browser clients as JSON:
 * {@code ws://host:8080/ws/usage?accountId=905551112233}.
 */
public class UsageWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(UsageWebSocketHandler.class);
    static final int SEND_TIME_LIMIT_MS = 5_000;
    static final int BUFFER_SIZE_LIMIT_BYTES = 64 * 1024;

    private final UsageFeed feed;
    private final ObjectMapper json;
    private final Map<String, UsageFeed.Subscription> subscriptions = new ConcurrentHashMap<>();

    public UsageWebSocketHandler(UsageFeed feed, ObjectMapper json) {
        this.feed = feed;
        this.json = json;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        String accountId = accountIdOf(session);
        if (accountId == null || accountId.isBlank()) {
            session.close(CloseStatus.BAD_DATA.withReason("accountId query parameter is required"));
            return;
        }
        // Slow clients get disconnected instead of blocking the threads that publish events.
        WebSocketSession out = new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, BUFFER_SIZE_LIMIT_BYTES);
        subscriptions.put(session.getId(), feed.subscribe(accountId, event -> send(out, event)));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        UsageFeed.Subscription subscription = subscriptions.remove(session.getId());
        if (subscription != null) subscription.close();
    }

    int openSubscriptions() {
        return subscriptions.size();
    }

    private void send(WebSocketSession out, UsageEvent event) {
        try {
            out.sendMessage(new TextMessage(json.writeValueAsString(UsageMessage.of(event))));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        } catch (IOException e) {
            log.debug("Dropping usage event for closed WebSocket {}: {}", out.getId(), e.toString());
        }
    }

    private static String accountIdOf(WebSocketSession session) {
        if (session.getUri() == null) return null;
        return UriComponentsBuilder.fromUri(session.getUri()).build().getQueryParams().getFirst("accountId");
    }

    /** Wire format kept separate from the domain event so the domain can evolve independently. */
    record UsageMessage(String type, String sessionId, String accountId, long grantedUnits, long usedUnits, String occurredAt) {
        static UsageMessage of(UsageEvent e) {
            return new UsageMessage(e.type().name(), e.sessionId(), e.accountId(), e.grantedUnits(), e.usedUnits(),
                    e.occurredAt().toString());
        }
    }
}
