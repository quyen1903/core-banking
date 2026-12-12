package com.quinnbank.core.auth.application.service;

import java.util.Optional;
import java.util.UUID;

import com.quinnbank.core.auth.application.LoginRejectedException;
import com.quinnbank.core.auth.application.command.LoginIdentityUserCommand;
import com.quinnbank.core.auth.application.port.in.CustomerSessionUseCase;
import com.quinnbank.core.auth.application.port.out.IdentityUserWritePort;
import com.quinnbank.core.auth.application.port.out.PasswordHashingPort;
import com.quinnbank.core.auth.application.port.out.SessionIdentityReadPort;
import com.quinnbank.core.auth.application.result.AuthenticatedCustomer;
import com.quinnbank.core.auth.application.result.SessionIdentity;
import com.quinnbank.core.auth.domain.model.IdentityUser;
 
public class CustomerLoginService implements CustomerSessionUseCase {

    private final PasswordHashingPort hashing;
    private final SessionIdentityReadPort session;

    public CustomerLoginService(
        PasswordHashingPort hashing,
        SessionIdentityReadPort session
    ) {
        this.hashing = hashing;
        this.session = session;
    }

    @Override
    public AuthenticatedCustomer authenticate(
        LoginIdentityUserCommand command, 
        UUID correlationId
    ){
        String normalizedUsername = IdentityUser.normalizeUsername(command.username());

        if(command.username() == null || command.username().isBlank()) throw new LoginRejectedException(LoginRejectedException.Reason.INVALID_CREDENTIALS);
        Optional<SessionIdentity> user = session.findByUsername(normalizedUsername);

        if(user.isEmpty()) {
            hashing.encode(command.password());
            throw new LoginRejectedException(LoginRejectedException.Reason.INVALID_CREDENTIALS);
        }; 
        
        throw new IllegalArgumentException("hehee") ;
    }


}
