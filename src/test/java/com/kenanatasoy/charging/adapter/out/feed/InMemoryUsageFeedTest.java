package com.kenanatasoy.charging.adapter.out.feed;

import com.kenanatasoy.charging.application.port.in.UsageFeed;
import com.kenanatasoy.charging.domain.model.UsageEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InMemoryUsageFeedTest {

    private final InMemoryUsageFeed feed = new InMemoryUsageFeed();

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void deliversOnlyToSubscribersOfTheSameAccount() {
        List<UsageEvent> a = new ArrayList<>();
        List<UsageEvent> b = new ArrayList<>();
        feed.subscribe("acc-a", a::add);
        feed.subscribe("acc-b", b::add);

        feed.publish(event("acc-a"));

        assertThat(a).hasSize(1);
        assertThat(b).isEmpty();
    }

    @Test
    void insideATransactionDeliversOnlyAfterCommit() {
        List<UsageEvent> received = new ArrayList<>();
        feed.subscribe("acc-a", received::add);
        TransactionSynchronizationManager.initSynchronization();

        feed.publish(event("acc-a"));
        assertThat(received).as("nothing before commit").isEmpty();

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        assertThat(received).hasSize(1);
    }

    @Test
    void rolledBackTransactionDeliversNothing() {
        List<UsageEvent> received = new ArrayList<>();
        feed.subscribe("acc-a", received::add);
        TransactionSynchronizationManager.initSynchronization();

        feed.publish(event("acc-a"));
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        assertThat(received).isEmpty();
    }

    @Test
    void closedSubscriptionStopsDeliveryAndIsCleanedUp() {
        List<UsageEvent> received = new ArrayList<>();
        UsageFeed.Subscription subscription = feed.subscribe("acc-a", received::add);

        subscription.close();
        feed.publish(event("acc-a"));

        assertThat(received).isEmpty();
        assertThat(feed.subscriberCount("acc-a")).isZero();
    }

    @Test
    void failingListenerDoesNotAffectOthers() {
        List<UsageEvent> received = new ArrayList<>();
        feed.subscribe("acc-a", e -> { throw new IllegalStateException("client gone"); });
        feed.subscribe("acc-a", received::add);

        feed.publish(event("acc-a"));

        assertThat(received).hasSize(1);
    }

    @Test
    void blankAccountIsRejected() {
        assertThatThrownBy(() -> feed.subscribe(" ", e -> {})).isInstanceOf(IllegalArgumentException.class);
    }

    private static UsageEvent event(String accountId) {
        return new UsageEvent(UsageEvent.Type.SESSION_STARTED, "s-1", accountId, 10, 0, Instant.EPOCH);
    }
}
