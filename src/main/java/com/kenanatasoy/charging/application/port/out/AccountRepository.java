package com.kenanatasoy.charging.application.port.out;

import com.kenanatasoy.charging.domain.model.Account;
import com.kenanatasoy.charging.domain.model.AccountId;

import java.util.Optional;

public interface AccountRepository {
    Optional<Account> findById(AccountId id);
    void save(Account account);
}
