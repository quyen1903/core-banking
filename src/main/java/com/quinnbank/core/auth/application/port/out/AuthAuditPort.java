package com.quinnbank.core.auth.application.port.out;

import com.quinnbank.core.auth.domain.enums.IdentityOwnerType;
import java.util.UUID;

public interface AuthAuditPort {
    enum Event {
        PASSWORD_AUTHENTICATED("SUCCESS"), LOGIN_REJECTED("FAILURE"), MFA_REQUIRED("DENIED"),
        PASSWORD_CHANGE_REQUIRED("DENIED"), LOGOUT("SUCCESS"), SESSION_REVOKED("DENIED");
        public final String outcome;
        Event(String outcome) { this.outcome = outcome; }
    }

    void record(Event event, IdentityOwnerType owner, UUID publicId);
}
