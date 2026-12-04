package com.quinnbank.core.auth.application.result;

import java.time.Instant;
import java.util.UUID;

public record AuthenticatedCustomer(
        UUID identityId, UUID publicUserId, long securityVersion, long credentialVersion, Instant authenticatedAt) {
}
