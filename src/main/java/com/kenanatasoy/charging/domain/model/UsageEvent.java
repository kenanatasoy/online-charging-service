package com.kenanatasoy.charging.domain.model;

import java.time.Instant;

/** Domain event emitted on every credit-control step; published to Kafka for rating/billing consumers. */
public record UsageEvent(Type type, String sessionId, String accountId, long grantedUnits, long usedUnits, Instant occurredAt) {
    public enum Type { SESSION_STARTED, SESSION_UPDATED, SESSION_TERMINATED }
}
