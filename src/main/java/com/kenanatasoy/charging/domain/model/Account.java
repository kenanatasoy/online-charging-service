package com.kenanatasoy.charging.domain.model;

/**
 * Aggregate root holding a prepaid balance in service units.
 * Units are reserved when a session starts or is updated, and debited when usage is reported.
 */
public class Account {

    private final AccountId id;
    private long balance;
    private long reserved;

    public Account(AccountId id, long balance, long reserved) {
        if (balance < 0 || reserved < 0 || reserved > balance) {
            throw new IllegalArgumentException("invalid account state");
        }
        this.id = id;
        this.balance = balance;
        this.reserved = reserved;
    }

    public long available() {
        return balance - reserved;
    }

    /** Reserves up to {@code requested} units; returns the granted amount (may be less than requested). */
    public long reserve(long requested) {
        if (requested <= 0) throw new IllegalArgumentException("requested units must be positive");
        long granted = Math.min(requested, available());
        if (granted == 0) throw new InsufficientBalanceException(id);
        reserved += granted;
        return granted;
    }

    /** Releases a previous reservation and debits the units actually used. */
    public void settle(long previouslyReserved, long used) {
        if (used < 0) throw new IllegalArgumentException("used units must not be negative");
        if (used > previouslyReserved) throw new IllegalArgumentException("used units exceed reservation");
        reserved -= previouslyReserved;
        balance -= used;
    }

    public AccountId id() { return id; }
    public long balance() { return balance; }
    public long reserved() { return reserved; }
}
