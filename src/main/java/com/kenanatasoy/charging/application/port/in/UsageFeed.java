package com.kenanatasoy.charging.application.port.in;

import com.kenanatasoy.charging.domain.model.UsageEvent;

import java.util.function.Consumer;

/** Inbound port for live, per-account usage notifications (used by the gRPC stream and WebSocket adapters). */
public interface UsageFeed {

    /** Registers a listener for committed usage events of one account. Close the subscription to stop receiving. */
    Subscription subscribe(String accountId, Consumer<UsageEvent> listener);

    interface Subscription extends AutoCloseable {
        @Override
        void close();
    }
}
