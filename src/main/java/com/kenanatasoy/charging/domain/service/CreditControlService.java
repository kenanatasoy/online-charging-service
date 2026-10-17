package com.kenanatasoy.charging.domain.service;

import com.kenanatasoy.charging.application.port.in.CreditControlUseCase;
import com.kenanatasoy.charging.application.port.out.AccountRepository;
import com.kenanatasoy.charging.application.port.out.SessionRepository;
import com.kenanatasoy.charging.application.port.out.UsageEventPublisher;
import com.kenanatasoy.charging.domain.model.*;

import java.time.Clock;
import java.time.Instant;

/**
 * Core credit-control logic. Has no Spring or persistence dependencies, so it can be unit-tested
 * in isolation; transactions are applied by the adapter layer (see config).
 */
public class CreditControlService implements CreditControlUseCase {

    private final AccountRepository accounts;
    private final SessionRepository sessions;
    private final UsageEventPublisher events;
    private final Clock clock;

    public CreditControlService(AccountRepository accounts, SessionRepository sessions,
                                UsageEventPublisher events, Clock clock) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.events = events;
        this.clock = clock;
    }

    @Override
    public Grant initial(String sessionId, String accountId, long requestedUnits) {
        SessionId sid = new SessionId(sessionId);
        if (sessions.exists(sid)) throw new DuplicateSessionException(sid);

        Account account = loadAccount(new AccountId(accountId));
        long granted = account.reserve(requestedUnits);
        ChargingSession session = ChargingSession.start(sid, account.id(), granted);

        accounts.save(account);
        sessions.save(session);
        publish(UsageEvent.Type.SESSION_STARTED, session, 0);
        return new Grant(sessionId, granted, account.available());
    }

    @Override
    public Grant update(String sessionId, long usedUnits, long requestedUnits) {
        ChargingSession session = loadSession(new SessionId(sessionId));
        session.ensureActive();
        Account account = loadAccount(session.accountId());

        account.settle(session.grantedUnits(), usedUnits);
        long granted = account.reserve(requestedUnits);
        session.regrant(granted);

        accounts.save(account);
        sessions.save(session);
        publish(UsageEvent.Type.SESSION_UPDATED, session, usedUnits);
        return new Grant(sessionId, granted, account.available());
    }

    @Override
    public void terminate(String sessionId, long usedUnits) {
        ChargingSession session = loadSession(new SessionId(sessionId));
        session.ensureActive();
        Account account = loadAccount(session.accountId());

        account.settle(session.grantedUnits(), usedUnits);
        session.terminate();

        accounts.save(account);
        sessions.save(session);
        publish(UsageEvent.Type.SESSION_TERMINATED, session, usedUnits);
    }

    private Account loadAccount(AccountId id) {
        return accounts.findById(id).orElseThrow(() -> new NotFoundException("Account not found: " + id.value()));
    }

    private ChargingSession loadSession(SessionId id) {
        return sessions.findById(id).orElseThrow(() -> new NotFoundException("Session not found: " + id.value()));
    }

    private void publish(UsageEvent.Type type, ChargingSession s, long used) {
        events.publish(new UsageEvent(type, s.id().value(), s.accountId().value(),
                s.grantedUnits(), used, Instant.now(clock)));
    }
}
