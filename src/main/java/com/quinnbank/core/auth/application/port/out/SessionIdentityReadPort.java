package com.quinnbank.core.auth.application.port.out;

import java.util.Optional;
import java.util.UUID;

import com.quinnbank.core.auth.application.result.SessionIdentity;

public interface SessionIdentityReadPort {
    Optional<SessionIdentity> findByUsername (String normalizedUsername);
    Optional<SessionIdentity> findById(UUID identityId);
    /** Requires a transaction; locks identity, credential, then login state in that order. */
    Optional<SessionIdentity> findForUpdate(UUID identityId);
}
