package com.kenanatasoy.charging.adapter.out.persistence;

import jakarta.persistence.*;

@Entity
@Table(name = "account")
class AccountEntity {
    @Id
    private String id;
    private long balance;
    private long reserved;
    /** Optimistic locking: concurrent updates on the same account fail fast instead of overspending. */
    @Version
    private long version;

    protected AccountEntity() {}

    AccountEntity(String id, long balance, long reserved) {
        this.id = id;
        this.balance = balance;
        this.reserved = reserved;
    }

    String getId() { return id; }
    long getBalance() { return balance; }
    long getReserved() { return reserved; }
    void setBalance(long balance) { this.balance = balance; }
    void setReserved(long reserved) { this.reserved = reserved; }
}
