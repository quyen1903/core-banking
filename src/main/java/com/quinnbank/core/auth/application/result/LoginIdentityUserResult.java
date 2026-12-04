package com.quinnbank.core.auth.application.result;

import java.util.UUID;
import com.quinnbank.core.auth.domain.enums.IdentityOwnerType;

public record LoginIdentityUserResult(
    UUID publicUserId,
    String status,
    IdentityOwnerType ownerType,
    long securityVersion,
    Long credentialVersion,
    NextStep nextStep
) {
    public enum NextStep { AUTHENTICATED, MFA_REQUIRED, PASSWORD_CHANGE_REQUIRED }
}
