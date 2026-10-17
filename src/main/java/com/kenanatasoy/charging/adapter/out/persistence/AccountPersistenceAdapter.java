package com.kenanatasoy.charging.adapter.out.persistence;

import com.kenanatasoy.charging.application.port.out.AccountRepository;
import com.kenanatasoy.charging.domain.model.Account;
import com.kenanatasoy.charging.domain.model.AccountId;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
class AccountPersistenceAdapter implements AccountRepository {

    private final AccountJpaRepository jpa;

    AccountPersistenceAdapter(AccountJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Account> findById(AccountId id) {
        return jpa.findById(id.value())
                .map(e -> new Account(new AccountId(e.getId()), e.getBalance(), e.getReserved()));
    }

    @Override
    public void save(Account account) {
        AccountEntity entity = jpa.findById(account.id().value())
                .orElseGet(() -> new AccountEntity(account.id().value(), account.balance(), account.reserved()));
        entity.setBalance(account.balance());
        entity.setReserved(account.reserved());
        jpa.save(entity);
    }
}
