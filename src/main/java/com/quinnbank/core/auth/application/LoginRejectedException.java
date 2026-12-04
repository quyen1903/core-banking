package com.quinnbank.core.auth.application;

/** Credential or eligibility rejection; callers must not expose the internal reason. */
public class LoginRejectedException extends IllegalArgumentException {
    public LoginRejectedException(String reason) {
        super(reason);
    }
}
