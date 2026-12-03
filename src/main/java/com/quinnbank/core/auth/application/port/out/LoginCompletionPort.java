package com.quinnbank.core.auth.application.port.out;

import com.quinnbank.core.auth.application.result.LoginIdentityUserResult;
import com.quinnbank.core.auth.domain.model.IdentityLoginState;

/** Commit a verified login before the web adapter may issue a session. */
@FunctionalInterface
public interface LoginCompletionPort {
    void complete(IdentityLoginState state, LoginIdentityUserResult verified);
}
