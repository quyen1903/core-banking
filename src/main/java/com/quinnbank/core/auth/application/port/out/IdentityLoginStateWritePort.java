package com.quinnbank.core.auth.application.port.out;

import java.util.Optional;
import java.util.UUID;

import com.quinnbank.core.auth.domain.model.IdentityLoginState;

public interface IdentityLoginStateWritePort {
    /**
     * Inserts a new state (null version), or updates an existing state using its
     * observed version. Stale or missing versioned state must be rejected rather
     * than overwritten or recreated. Identity and creation time are immutable.
     *
     * Returns the persisted state, including its current version. Use that
     * returned state for subsequent changes; saving does not mutate the input's
     * version. Participates in an enclosing transaction when one exists.
     */
    IdentityLoginState save(IdentityLoginState loginState);
    Optional<IdentityLoginState> findByUserId(UUID userId);

    /** Records a failure against the latest state, committing independently of login rejection. */
    void recordFailedAttempt(UUID userId);
}
