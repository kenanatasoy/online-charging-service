package com.kenanatasoy.charging.domain;

import com.kenanatasoy.charging.application.port.in.CreditControlUseCase.Grant;
import com.kenanatasoy.charging.application.port.out.AccountRepository;
import com.kenanatasoy.charging.application.port.out.SessionRepository;
import com.kenanatasoy.charging.application.port.out.UsageEventPublisher;
import com.kenanatasoy.charging.domain.model.*;
import com.kenanatasoy.charging.domain.service.CreditControlService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;

import static org.assertj.core.api.Assertions.*;

/** Pure unit tests: the domain runs with in-memory fakes, no Spring context. */
class CreditControlServiceTest {

    private final Map<String, Account> accounts = new HashMap<>();
    private final Map<String, ChargingSession> sessions = new HashMap<>();
    private final List<UsageEvent> published = new ArrayList<>();
    private CreditControlService service;

    @BeforeEach
    void setUp() {
        AccountRepository accountRepo = new AccountRepository() {
            public Optional<Account> findById(AccountId id) { return Optional.ofNullable(accounts.get(id.value())); }
            public void save(Account a) { accounts.put(a.id().value(), a); }
        };
        SessionRepository sessionRepo = new SessionRepository() {
            public Optional<ChargingSession> findById(SessionId id) { return Optional.ofNullable(sessions.get(id.value())); }
            public boolean exists(SessionId id) { return sessions.containsKey(id.value()); }
            public void save(ChargingSession s) { sessions.put(s.id().value(), s); }
        };
        UsageEventPublisher publisher = published::add;
        Clock clock = Clock.fixed(Instant.parse("2026-10-17T10:00:00Z"), ZoneOffset.UTC);
        service = new CreditControlService(accountRepo, sessionRepo, publisher, clock);
        accounts.put("acc-1", new Account(new AccountId("acc-1"), 100, 0));
    }

    @Test
    void initialReservesRequestedUnits() {
        Grant grant = service.initial("s-1", "acc-1", 30);

        assertThat(grant.grantedUnits()).isEqualTo(30);
        assertThat(grant.remainingBalance()).isEqualTo(70);
        assertThat(published).extracting(UsageEvent::type).containsExactly(UsageEvent.Type.SESSION_STARTED);
    }

    @Test
    void grantIsCappedByAvailableBalance() {
        Grant grant = service.initial("s-1", "acc-1", 500);
        assertThat(grant.grantedUnits()).isEqualTo(100);
    }

    @Test
    void updateDebitsUsageAndReservesAgain() {
        service.initial("s-1", "acc-1", 30);

        Grant grant = service.update("s-1", 20, 30);

        Account account = accounts.get("acc-1");
        assertThat(account.balance()).isEqualTo(80);
        assertThat(account.reserved()).isEqualTo(30);
        assertThat(grant.grantedUnits()).isEqualTo(30);
    }

    @Test
    void terminateSettlesAndClosesSession() {
        service.initial("s-1", "acc-1", 30);

        service.terminate("s-1", 10);

        assertThat(accounts.get("acc-1").balance()).isEqualTo(90);
        assertThat(accounts.get("acc-1").reserved()).isZero();
        assertThat(sessions.get("s-1").status()).isEqualTo(ChargingSession.Status.TERMINATED);
    }

    @Test
    void usageAboveGrantIsRejected() {
        service.initial("s-1", "acc-1", 30);
        assertThatThrownBy(() -> service.terminate("s-1", 31)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void emptyBalanceIsRejected() {
        accounts.put("acc-2", new Account(new AccountId("acc-2"), 0, 0));
        assertThatThrownBy(() -> service.initial("s-2", "acc-2", 10)).isInstanceOf(InsufficientBalanceException.class);
    }

    @Test
    void duplicateSessionIsRejected() {
        service.initial("s-1", "acc-1", 10);
        assertThatThrownBy(() -> service.initial("s-1", "acc-1", 10)).isInstanceOf(DuplicateSessionException.class);
    }

    @Test
    void terminatedSessionCannotBeUpdated() {
        service.initial("s-1", "acc-1", 10);
        service.terminate("s-1", 5);
        assertThatThrownBy(() -> service.update("s-1", 0, 10)).isInstanceOf(SessionNotActiveException.class);
    }
}
