package com.quinnbank.core.auth.application.service;

import com.quinnbank.core.auth.application.SessionLoginRejectedException;
import com.quinnbank.core.auth.application.SessionLoginRejectedException.Reason;
import com.quinnbank.core.auth.application.port.out.AuthenticationAuditPort;
import com.quinnbank.core.auth.application.port.out.AuthenticationAuditPort.Action;
import com.quinnbank.core.auth.application.port.out.IdentityLoginStateWritePort;
import com.quinnbank.core.auth.application.port.out.SessionIdentityReadPort;
import com.quinnbank.core.auth.application.port.out.SessionLoginDecisionPort;
import com.quinnbank.core.auth.application.result.AuthenticatedCustomer;
import com.quinnbank.core.auth.application.result.SessionIdentity;
import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;

/** The transaction adapter invokes each operation in an independent, short transaction. */
public final class SessionLoginDecisionService implements SessionLoginDecisionPort {
    private final SessionIdentityReadPort identities;
    private final IdentityLoginStateWritePort loginStates;
    private final AuthenticationAuditPort audit;
    private final Clock clock;
    private final Duration failureWindow;
    private final Duration lockDuration;

    public SessionLoginDecisionService(SessionIdentityReadPort identities, IdentityLoginStateWritePort loginStates,
            AuthenticationAuditPort audit, Clock clock, Duration failureWindow, Duration lockDuration) {
        this.identities = identities;
        this.loginStates = loginStates;
        this.audit = audit;
        this.clock = clock;
        this.failureWindow = failureWindow;
        this.lockDuration = lockDuration;
    }

    @Override
    public AuthenticatedCustomer accept(SessionIdentity verified, UUID correlationId) {
        SessionIdentity current = identities.findForUpdate(verified.user().getId()).orElse(null);
        var now = clock.instant();
        if (current == null || CustomerSessionService.rejection(current, now) != null
                || !Objects.equals(current.user().getVersion(), verified.user().getVersion())
                || current.user().getSecurityVersion() != verified.user().getSecurityVersion()
                || !Objects.equals(current.credential().getVersion(), verified.credential().getVersion())) {
            // The transaction adapter commits this denial evidence before propagating the rejection.
            audit.append(verified.user().getPublicId(), Action.INVALID_CREDENTIALS, correlationId);
            throw new SessionLoginRejectedException(Reason.INVALID_CREDENTIALS);
        }
        current.loginState().recordSuccessfulLogin(now);
        loginStates.save(current.loginState());
        audit.append(current.user().getPublicId(), Action.PASSWORD_AUTHENTICATED, correlationId);
        return new AuthenticatedCustomer(current.user().getId(), current.user().getPublicId(),
                current.user().getSecurityVersion(), current.credential().getVersion(), now);
    }

    @Override
    public void reject(SessionIdentity identity, Reason reason, boolean wrongPassword, UUID correlationId) {
        if (identity != null && wrongPassword) {
            identities.findForUpdate(identity.user().getId()).ifPresent(current -> {
                current.loginState().recordFailedAttempt(clock.instant(), failureWindow, lockDuration);
                loginStates.save(current.loginState());
            });
        }
        audit.append(identity == null ? null : identity.user().getPublicId(), Action.valueOf(reason.name()), correlationId);
    }

    @Override
    public void record(UUID publicUserId, Action action, UUID correlationId) {
        audit.append(publicUserId, action, correlationId);
    }
}
