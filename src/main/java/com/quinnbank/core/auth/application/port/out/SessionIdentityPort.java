package com.quinnbank.core.auth.application.port.out;

import java.util.UUID;

public interface SessionIdentityPort {
    boolean isCurrent(UUID publicId, long securityVersion, long credentialVersion);
}
