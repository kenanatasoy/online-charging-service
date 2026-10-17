package com.kenanatasoy.charging.application.port.out;

import com.kenanatasoy.charging.domain.model.ChargingSession;
import com.kenanatasoy.charging.domain.model.SessionId;

import java.util.Optional;

public interface SessionRepository {
    Optional<ChargingSession> findById(SessionId id);
    boolean exists(SessionId id);
    void save(ChargingSession session);
}
