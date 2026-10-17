package com.kenanatasoy.charging.adapter.out.persistence;

import jakarta.persistence.*;

@Entity
@Table(name = "charging_session")
class SessionEntity {
    @Id
    private String id;
    @Column(name = "account_id")
    private String accountId;
    @Column(name = "granted_units")
    private long grantedUnits;
    private String status;
    @Version
    private long version;

    protected SessionEntity() {}

    SessionEntity(String id, String accountId, long grantedUnits, String status) {
        this.id = id;
        this.accountId = accountId;
        this.grantedUnits = grantedUnits;
        this.status = status;
    }

    String getId() { return id; }
    String getAccountId() { return accountId; }
    long getGrantedUnits() { return grantedUnits; }
    String getStatus() { return status; }
    void setGrantedUnits(long grantedUnits) { this.grantedUnits = grantedUnits; }
    void setStatus(String status) { this.status = status; }
}
