package com.kenanatasoy.charging.config;

import com.kenanatasoy.charging.application.port.in.CreditControlUseCase;
import com.kenanatasoy.charging.application.port.out.AccountRepository;
import com.kenanatasoy.charging.application.port.out.SessionRepository;
import com.kenanatasoy.charging.application.port.out.UsageEventPublisher;
import com.kenanatasoy.charging.domain.service.CreditControlService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.List;

/** Wires the framework-free domain service and wraps it in a transaction boundary. */
@Configuration
public class DomainConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    CreditControlUseCase creditControlUseCase(AccountRepository accounts, SessionRepository sessions,
                                              List<UsageEventPublisher> publishers, Clock clock,
                                              PlatformTransactionManager txManager) {
        // Fan out every domain event to all outbound publishers (Kafka + live in-memory feed).
        UsageEventPublisher events = event -> publishers.forEach(p -> p.publish(event));
        CreditControlService service = new CreditControlService(accounts, sessions, events, clock);
        return new TransactionalCreditControl(service, new TransactionTemplate(txManager));
    }

    /** Decorator applying a transaction per use-case call without leaking Spring into the domain. */
    record TransactionalCreditControl(CreditControlUseCase delegate, TransactionTemplate tx) implements CreditControlUseCase {
        @Override public Grant initial(String sessionId, String accountId, long requested) {
            return tx.execute(s -> delegate.initial(sessionId, accountId, requested));
        }
        @Override public Grant update(String sessionId, long used, long requested) {
            return tx.execute(s -> delegate.update(sessionId, used, requested));
        }
        @Override public void terminate(String sessionId, long used) {
            tx.executeWithoutResult(s -> delegate.terminate(sessionId, used));
        }
    }
}
