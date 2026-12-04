package com.quinnbank.core.auth.application;

import com.quinnbank.core.auth.application.result.SessionIdentity;
import com.quinnbank.core.auth.domain.enums.IdentityOwnerType;
import com.quinnbank.core.auth.domain.enums.IdentityStatus;
import com.quinnbank.core.auth.domain.model.IdentityCredential;
import com.quinnbank.core.auth.domain.model.IdentityLoginState;
import com.quinnbank.core.auth.domain.model.IdentityUser;
import java.time.Instant;
import java.util.UUID;

final class SessionTestFixtures {
    static final Instant NOW = Instant.parse("2026-12-04T09:00:00Z");
    static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000101");
    static final UUID PUBLIC_ID = UUID.fromString("00000000-0000-0000-0000-000000000102");
    static final UUID CORRELATION = UUID.fromString("00000000-0000-0000-0000-000000000103");

    static SessionIdentity customer() {
        return identity(IdentityOwnerType.CUSTOMER, IdentityStatus.ACTIVE, false, 1, 0, false);
    }

    static SessionIdentity identity(IdentityOwnerType owner, IdentityStatus status, boolean passwordChange,
            long securityVersion, long credentialVersion, boolean locked) {
        var user = IdentityUser.restore(ID, PUBLIC_ID, "synthetic.customer", owner,
                UUID.fromString("00000000-0000-0000-0000-000000000104"), status, securityVersion, NOW, NOW, 0L);
        var credential = IdentityCredential.restore(ID, PUBLIC_ID, "encoded-local-only", NOW,
                passwordChange, NOW, NOW, credentialVersion);
        var state = IdentityLoginState.restore(ID, locked ? 6 : 0, locked ? NOW : null,
                locked ? NOW : null, locked ? NOW.plusSeconds(60) : null, null, NOW, NOW, 0);
        return new SessionIdentity(user, credential, state);
    }
}
