package com.quinnbank.core.auth.application.port.out;

import com.quinnbank.core.auth.application.result.SessionIdentity;
import java.util.Optional;
import java.util.UUID;

public interface SessionIdentityReadPort {
    Optional<SessionIdentity> findByUsername(String normalizedUsername);
    Optional<SessionIdentity> findById(UUID identityId);
    /** Requires a transaction; locks identity, credential, then login state in that order. */
    Optional<SessionIdentity> findForUpdate(UUID identityId);
}
