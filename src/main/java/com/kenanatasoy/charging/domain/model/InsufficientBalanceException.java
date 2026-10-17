package com.kenanatasoy.charging.domain.model;

public class InsufficientBalanceException extends RuntimeException {
    public InsufficientBalanceException(AccountId id) {
        super("No available balance for account " + id.value());
    }
}
