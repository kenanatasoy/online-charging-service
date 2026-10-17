package com.kenanatasoy.charging.application.port.in;

/** Inbound port: the three credit-control operations of a charging session (Ro/Gy CCR-I/U/T). */
public interface CreditControlUseCase {

    Grant initial(String sessionId, String accountId, long requestedUnits);

    Grant update(String sessionId, long usedUnits, long requestedUnits);

    void terminate(String sessionId, long usedUnits);

    record Grant(String sessionId, long grantedUnits, long remainingBalance) {}
}
