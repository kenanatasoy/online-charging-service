package com.kenanatasoy.charging.domain.model;

public class SessionNotActiveException extends RuntimeException {
    public SessionNotActiveException(SessionId id) {
        super("Session is not active: " + id.value());
    }
}
