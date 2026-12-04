package com.quinnbank.core.auth.adapter.out.configuration;

import com.quinnbank.core.auth.application.SessionLoginRejectedException;
import com.quinnbank.core.auth.application.SessionLoginRejectedException.Reason;
import com.quinnbank.core.auth.application.port.out.AuthenticationAuditPort.Action;
import com.quinnbank.core.auth.application.port.out.SessionLoginDecisionPort;
import com.quinnbank.core.auth.application.result.AuthenticatedCustomer;
import com.quinnbank.core.auth.application.result.SessionIdentity;
import java.util.UUID;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public class TransactionalSessionLoginDecisions implements SessionLoginDecisionPort {
    private final SessionLoginDecisionPort delegate;

    public TransactionalSessionLoginDecisions(SessionLoginDecisionPort delegate) {
        this.delegate = delegate;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, noRollbackFor = SessionLoginRejectedException.class)
    public AuthenticatedCustomer accept(SessionIdentity verified, UUID correlationId) {
        return delegate.accept(verified, correlationId);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void reject(SessionIdentity identity, Reason reason, boolean wrongPassword, UUID correlationId) {
        delegate.reject(identity, reason, wrongPassword, correlationId);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(UUID publicUserId, Action action, UUID correlationId) {
        delegate.record(publicUserId, action, correlationId);
    }
}
