package com.kenanatasoy.charging.adapter.out.persistence;

import com.kenanatasoy.charging.application.port.out.SessionRepository;
import com.kenanatasoy.charging.domain.model.AccountId;
import com.kenanatasoy.charging.domain.model.ChargingSession;
import com.kenanatasoy.charging.domain.model.SessionId;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
class SessionPersistenceAdapter implements SessionRepository {

    private final SessionJpaRepository jpa;

    SessionPersistenceAdapter(SessionJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<ChargingSession> findById(SessionId id) {
        return jpa.findById(id.value()).map(e -> new ChargingSession(
                new SessionId(e.getId()), new AccountId(e.getAccountId()),
                e.getGrantedUnits(), ChargingSession.Status.valueOf(e.getStatus())));
    }

    @Override
    public boolean exists(SessionId id) {
        return jpa.existsById(id.value());
    }

    @Override
    public void save(ChargingSession session) {
        SessionEntity entity = jpa.findById(session.id().value())
                .orElseGet(() -> new SessionEntity(session.id().value(), session.accountId().value(),
                        session.grantedUnits(), session.status().name()));
        entity.setGrantedUnits(session.grantedUnits());
        entity.setStatus(session.status().name());
        jpa.save(entity);
    }
}
