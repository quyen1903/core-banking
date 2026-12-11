package com.quinnbank.core.auth.application.port.in;

import java.util.UUID;

import com.quinnbank.core.auth.application.command.LoginIdentityUserCommand;
import com.quinnbank.core.auth.application.result.AuthenticatedCustomer;

public interface CustomerSessionUseCase {
    AuthenticatedCustomer authenticate(LoginIdentityUserCommand command, UUID correlationId);

}
