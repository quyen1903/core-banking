package com.quinnbank.core.auth.application.port.out;

import java.util.UUID;

public interface AuthenticationAuditPort {
    enum Action {
        PASSWORD_AUTHENTICATED, INVALID_CREDENTIALS, PASSWORD_CHANGE_REQUIRED,
        MFA_REQUIRED, LOGOUT, SESSION_INVALIDATED
    }

    void append(UUID publicUserId, Action action, UUID correlationId);
}
