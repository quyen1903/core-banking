package com.quinnbank.core.auth.application;

/** The observed login state can no longer be used for a write. Reload and re-evaluate the operation. */
public final class IdentityLoginStateConflictException extends RuntimeException {

    
    public IdentityLoginStateConflictException() {
        super("Identity login state changed before it could be saved.");
    }

    public IdentityLoginStateConflictException(Throwable cause) {
        super("Identity login state changed before it could be saved.", cause);
    }
}
