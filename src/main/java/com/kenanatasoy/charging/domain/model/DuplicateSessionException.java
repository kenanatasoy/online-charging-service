package com.kenanatasoy.charging.domain.model;

public class DuplicateSessionException extends RuntimeException {
    public DuplicateSessionException(SessionId id) {
        super("Session already exists: " + id.value());
    }
}
