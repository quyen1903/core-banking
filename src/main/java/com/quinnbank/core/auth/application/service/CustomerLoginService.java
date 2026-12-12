package com.quinnbank.core.auth.application.service;

import java.util.Optional;
import java.util.UUID;

import com.quinnbank.core.auth.application.LoginRejectedException;
import com.quinnbank.core.auth.application.command.LoginIdentityUserCommand;
import com.quinnbank.core.auth.application.port.in.CustomerSessionUseCase;
import com.quinnbank.core.auth.application.port.out.IdentityUserWritePort;
import com.quinnbank.core.auth.application.result.AuthenticatedCustomer;
import com.quinnbank.core.auth.domain.model.IdentityUser;
import com.quinnbank.core.auth.application.LoginRejectedException.Reason;
 
public class CustomerLoginService implements CustomerSessionUseCase {

    private final IdentityUserWritePort users;

    public CustomerLoginService(IdentityUserWritePort users) {
        this.users = users;
    }

    @Override
    public AuthenticatedCustomer authenticate(
        LoginIdentityUserCommand command, 
        UUID correlationId
    ){
        if(command.username() == null || command.username().isBlank()) throw new LoginRejectedException(Reason.INVALID_CREDENTIALS);
        Optional<IdentityUser> user = users.findByUsernameNormalized(command.username());

        if(user.isEmpty()) throw new LoginRejectedException(Reason.INVALID_CREDENTIALS); 
        
        throw new IllegalArgumentException("hehee") ;
    }


}
