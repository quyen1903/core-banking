package com.quinnbank.core.auth.application.port.out;

import com.quinnbank.core.auth.application.SessionLoginRejectedException.Reason;
import com.quinnbank.core.auth.application.result.AuthenticatedCustomer;
import com.quinnbank.core.auth.application.result.SessionIdentity;
import java.util.UUID;

public interface SessionLoginDecisionPort {
    /** Rechecks the verified snapshot under locks and commits success state and audit atomically. */
    AuthenticatedCustomer accept(SessionIdentity verified, UUID correlationId);
    /** Commits denial evidence and, for a wrong password, the failure counter before rejection. */
    void reject(SessionIdentity identity, Reason reason, boolean wrongPassword, UUID correlationId);
    void record(UUID publicUserId, AuthenticationAuditPort.Action action, UUID correlationId);
}
