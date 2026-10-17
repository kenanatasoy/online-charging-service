package com.kenanatasoy.charging.domain.model;

/** A credit-control session (Diameter CCR-Initial / Update / Termination lifecycle). */
public class ChargingSession {

    public enum Status { ACTIVE, TERMINATED }

    private final SessionId id;
    private final AccountId accountId;
    private long grantedUnits;
    private Status status;

    public ChargingSession(SessionId id, AccountId accountId, long grantedUnits, Status status) {
        this.id = id;
        this.accountId = accountId;
        this.grantedUnits = grantedUnits;
        this.status = status;
    }

    public static ChargingSession start(SessionId id, AccountId accountId, long granted) {
        return new ChargingSession(id, accountId, granted, Status.ACTIVE);
    }

    public void regrant(long granted) {
        ensureActive();
        this.grantedUnits = granted;
    }

    public void terminate() {
        ensureActive();
        this.grantedUnits = 0;
        this.status = Status.TERMINATED;
    }

    public void ensureActive() {
        if (status != Status.ACTIVE) throw new SessionNotActiveException(id);
    }

    public SessionId id() { return id; }
    public AccountId accountId() { return accountId; }
    public long grantedUnits() { return grantedUnits; }
    public Status status() { return status; }
}
