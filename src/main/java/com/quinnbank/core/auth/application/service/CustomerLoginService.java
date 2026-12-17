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

        this.dummieHash = password.encode(UUID.randomUUID().toString());
    }

    @Override
    
    public AuthenticatedCustomer authenticate(
        LoginIdentityUserCommand command, 
        UUID correlationId
    ){
        String username = IdentityUser.normalizeUsername(command.username());

        if(username == null || username.length() > 32 || command.password() == null || command.password().isEmpty() || command.password().length() > 1024){
            throw new LoginRejectedException(LoginRejectedException.Reason.INVALID_CREDENTIALS);
        }

        SessionIdentity identity = session.findByUsername(username).orElse(null);
        
        boolean matches = password.matches(
            command.password(),
            identity == null ? dummieHash : identity.credential().getPasswordHash()
        );

        if(!matches) throw new LoginRejectedException(LoginRejectedException.Reason.INVALID_CREDENTIALS);
 
        throw new LoginRejectedException(LoginRejectedException.Reason.INVALID_CREDENTIALS);
    }

}
