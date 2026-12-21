package com.kenanatasoy.charging.adapter.in.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenanatasoy.charging.application.port.in.UsageFeed;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
class WebSocketConfig implements WebSocketConfigurer {

    private final UsageWebSocketHandler handler;
    private final String[] allowedOrigins;

    WebSocketConfig(UsageFeed feed, ObjectMapper json,
                    @Value("${charging.websocket.allowed-origins:*}") String[] allowedOrigins) {
        this.handler = new UsageWebSocketHandler(feed, json);
        this.allowedOrigins = allowedOrigins;
    }

    @Bean
    UsageWebSocketHandler usageWebSocketHandler() {
        return handler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws/usage").setAllowedOriginPatterns(allowedOrigins);
    }
}
