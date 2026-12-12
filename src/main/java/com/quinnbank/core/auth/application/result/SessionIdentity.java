package com.quinnbank.core.auth.application.result;

import com.quinnbank.core.auth.domain.model.IdentityCredential;
import com.quinnbank.core.auth.domain.model.IdentityLoginState;
import com.quinnbank.core.auth.domain.model.IdentityUser;

//Sensitive information must never appear in the logs
public record SessionIdentity(
    IdentityUser user, 
    IdentityCredential credential, 
    IdentityLoginState loginState
) {
    public String toString(){
        return "SessionIdentity[redacted]";
    }
}
