package com.kenanatasoy.charging.domain.model;

import java.util.Objects;

/** Subscriber account identifier (e.g. MSISDN). */
public record AccountId(String value) {
    public AccountId {
        Objects.requireNonNull(value, "accountId");
        if (value.isBlank()) throw new IllegalArgumentException("accountId must not be blank");
    }
}
