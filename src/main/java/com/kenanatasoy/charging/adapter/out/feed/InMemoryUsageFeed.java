package com.kenanatasoy.charging.adapter.out.feed;

import com.kenanatasoy.charging.application.port.in.UsageFeed;
import com.kenanatasoy.charging.application.port.out.UsageEventPublisher;
import com.kenanatasoy.charging.domain.model.UsageEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Fans usage events out to live subscribers in this instance.
 * <p>
 * Events are delivered only after the surrounding transaction commits, so a client never sees a
 * grant that was later rolled back (e.g. by an optimistic-locking conflict). Kafka remains the
 * durable, cross-instance channel; this feed is for low-latency UIs and streaming clients.
 */
@Component
public class InMemoryUsageFeed implements UsageFeed, UsageEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(InMemoryUsageFeed.class);

    private final Map<String, Set<Consumer<UsageEvent>>> listeners = new ConcurrentHashMap<>();

    @Override
    public Subscription subscribe(String accountId, Consumer<UsageEvent> listener) {
        if (accountId == null || accountId.isBlank()) throw new IllegalArgumentException("accountId is required");
        listeners.computeIfAbsent(accountId, k -> ConcurrentHashMap.newKeySet()).add(listener);
        return () -> listeners.computeIfPresent(accountId, (k, set) -> {
            set.remove(listener);
            return set.isEmpty() ? null : set;
        });
    }

    @Override
    public void publish(UsageEvent event) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    deliver(event);
                }
            });
        } else {
            deliver(event);
        }
    }

    int subscriberCount(String accountId) {
        Set<Consumer<UsageEvent>> set = listeners.get(accountId);
        return set == null ? 0 : set.size();
    }

    private void deliver(UsageEvent event) {
        Set<Consumer<UsageEvent>> set = listeners.get(event.accountId());
        if (set == null) return;
        for (Consumer<UsageEvent> listener : set) {
            try {
                listener.accept(event);
            } catch (RuntimeException e) {
                // One broken client must not affect the others or the charging transaction.
                log.warn("Usage listener failed for account {}: {}", event.accountId(), e.toString());
            }
        }
    }
}
