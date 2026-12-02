package com.quinnbank.core.auth.application.service;

public final class IdentityUserConflictException extends RuntimeException {
     public IdentityUserConflictException() {
        super("Identity user changed before it could be saved.");
    }
    public IdentityUserConflictException(Throwable cause) {
        super("Identity user state changed before it could be saved.", cause);
    }
}
