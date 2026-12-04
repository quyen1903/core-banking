package com.quinnbank.core.auth.application.result;

import com.quinnbank.core.auth.domain.model.IdentityCredential;
import com.quinnbank.core.auth.domain.model.IdentityLoginState;
import com.quinnbank.core.auth.domain.model.IdentityUser;

/** Internal snapshot; never serialize this credential-bearing object to HTTP or a session. */
public record SessionIdentity(IdentityUser user, IdentityCredential credential, IdentityLoginState loginState) {
    @Override
    public String toString() {
        return "SessionIdentity[redacted]";
    }
}
