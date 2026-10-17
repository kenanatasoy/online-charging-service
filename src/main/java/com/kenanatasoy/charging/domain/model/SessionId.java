package com.kenanatasoy.charging.domain.model;

import java.util.Objects;

/** Credit-control session identifier (maps to Diameter Session-Id). */
public record SessionId(String value) {
    public SessionId {
        Objects.requireNonNull(value, "sessionId");
        if (value.isBlank()) throw new IllegalArgumentException("sessionId must not be blank");
    }
}
