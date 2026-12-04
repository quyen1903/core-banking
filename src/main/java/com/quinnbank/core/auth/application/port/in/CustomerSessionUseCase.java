package com.quinnbank.core.auth.application.port.in;

import com.quinnbank.core.auth.application.command.LoginIdentityUserCommand;
import com.quinnbank.core.auth.application.result.AuthenticatedCustomer;
import java.util.UUID;

public interface CustomerSessionUseCase {
    AuthenticatedCustomer authenticate(LoginIdentityUserCommand command, UUID correlationId);
    boolean isCurrent(AuthenticatedCustomer customer);
    void recordLogout(UUID publicUserId, UUID correlationId);
    void recordInvalidation(UUID publicUserId, UUID correlationId);
}
