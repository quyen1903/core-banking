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

    private final PasswordHashingPort password;
    private final SessionIdentityReadPort session;
    private final String dummieHash;

    public CustomerLoginService(
        PasswordHashingPort password,
        SessionIdentityReadPort session
    ) {
        this.password = password;
        this.session = session;

        this.dummieHash = password.encode("local-only-nonexistent-identity");
    }

    @Override
    public AuthenticatedCustomer authenticate(
        LoginIdentityUserCommand command, 
        UUID correlationId
    ){
        String normalizedUsername = IdentityUser.normalizeUsername(command.username());

        if(command.username() == null || command.username().isBlank()) throw new LoginRejectedException(LoginRejectedException.Reason.INVALID_CREDENTIALS);
        Optional<SessionIdentity> identity = session.findByUsername(normalizedUsername);

        if(identity.isEmpty()) {
            throw new LoginRejectedException(LoginRejectedException.Reason.INVALID_CREDENTIALS);
        };
        
        boolean match = password.matches(command.password(), identity == null ? dummieHash : identity.credential().getPasswordHash());
        throw new IllegalArgumentException("hehee") ;
    }


}
