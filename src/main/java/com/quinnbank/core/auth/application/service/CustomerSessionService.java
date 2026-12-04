package com.quinnbank.core.auth.application.service;

import com.quinnbank.core.auth.application.SessionLoginRejectedException;
import com.quinnbank.core.auth.application.SessionLoginRejectedException.Reason;
import com.quinnbank.core.auth.application.command.LoginIdentityUserCommand;
import com.quinnbank.core.auth.application.port.in.CustomerSessionUseCase;
import com.quinnbank.core.auth.application.port.out.AuthenticationAuditPort.Action;
import com.quinnbank.core.auth.application.port.out.PasswordHashingPort;
import com.quinnbank.core.auth.application.port.out.SessionIdentityReadPort;
import com.quinnbank.core.auth.application.port.out.SessionLoginDecisionPort;
import com.quinnbank.core.auth.application.result.AuthenticatedCustomer;
import com.quinnbank.core.auth.application.result.SessionIdentity;
import com.quinnbank.core.auth.domain.enums.IdentityOwnerType;
import com.quinnbank.core.auth.domain.enums.IdentityStatus;
import com.quinnbank.core.auth.domain.model.IdentityUser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

public final class CustomerSessionService implements CustomerSessionUseCase {
    private static final Duration ABSOLUTE_LIFETIME = Duration.ofHours(8);
    private final SessionIdentityReadPort identities;
    private final SessionLoginDecisionPort decisions;
    private final PasswordHashingPort passwords;
    private final Clock clock;
    private final String dummyHash;

    public CustomerSessionService(SessionIdentityReadPort identities, SessionLoginDecisionPort decisions,
            PasswordHashingPort passwords, Clock clock) {
        this.identities = identities;
        this.decisions = decisions;
        this.passwords = passwords;
        this.clock = clock;
        // A timing equalizer, never a usable login credential. Only the framework hashes passwords.
        this.dummyHash = passwords.encode("local-only-nonexistent-identity");
    }

    @Override
    public AuthenticatedCustomer authenticate(LoginIdentityUserCommand command, UUID correlationId) {
        String username = IdentityUser.normalizeUsername(command.username());
        if (username == null || username.length() > 100 || command.password() == null
                || command.password().isEmpty() || command.password().length() > 1024) {
            decisions.reject(null, Reason.INVALID_CREDENTIALS, false, correlationId);
            throw new SessionLoginRejectedException(Reason.INVALID_CREDENTIALS);
        }
        SessionIdentity identity = identities.findByUsername(username).orElse(null);
        // No transaction or database locks are held during the expensive password comparison.
        boolean matches = passwords.matches(command.password(),
                identity == null ? dummyHash : identity.credential().getPasswordHash());
        Reason rejection = !matches || identity == null ? Reason.INVALID_CREDENTIALS : rejection(identity, clock.instant());
        if (rejection != null) {
            decisions.reject(identity, rejection, !matches, correlationId);
            throw new SessionLoginRejectedException(rejection);
        }
        return decisions.accept(identity, correlationId);
    }

    static Reason rejection(SessionIdentity identity, Instant now) {
        if (identity.user().getStatus() != IdentityStatus.ACTIVE || identity.loginState().isLockedAt(now)) {
            return Reason.INVALID_CREDENTIALS;
        }
        if (identity.user().getOwnerType() != IdentityOwnerType.CUSTOMER) {
            return Reason.MFA_REQUIRED;
        }
        return identity.credential().isMustChangePassword() ? Reason.PASSWORD_CHANGE_REQUIRED : null;
    }

    @Override
    public boolean isCurrent(AuthenticatedCustomer customer) {
        Instant now = clock.instant();
        if (customer.authenticatedAt().isAfter(now)
                || !now.isBefore(customer.authenticatedAt().plus(ABSOLUTE_LIFETIME))) {
            return false;
        }
        return identities.findById(customer.identityId())
                .filter(identity -> rejection(identity, now) == null)
                .filter(identity -> identity.user().getPublicId().equals(customer.publicUserId()))
                .filter(identity -> identity.user().getSecurityVersion() == customer.securityVersion())
                .filter(identity -> identity.credential().getVersion() == customer.credentialVersion())
                .isPresent();
    }

    @Override
    public void recordLogout(UUID publicUserId, UUID correlationId) {
        decisions.record(publicUserId, Action.LOGOUT, correlationId);
    }

    @Override
    public void recordInvalidation(UUID publicUserId, UUID correlationId) {
        decisions.record(publicUserId, Action.SESSION_INVALIDATED, correlationId);
    }
}
