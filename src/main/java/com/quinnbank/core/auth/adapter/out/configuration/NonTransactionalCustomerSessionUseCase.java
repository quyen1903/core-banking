package com.quinnbank.core.auth.adapter.out.configuration;

import com.quinnbank.core.auth.application.command.LoginIdentityUserCommand;
import com.quinnbank.core.auth.application.port.in.CustomerSessionUseCase;
import com.quinnbank.core.auth.application.result.AuthenticatedCustomer;
import java.util.UUID;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Suspend any caller transaction before hashing; decision writes use their own short transactions. */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class NonTransactionalCustomerSessionUseCase implements CustomerSessionUseCase {
    private final CustomerSessionUseCase delegate;

    public NonTransactionalCustomerSessionUseCase(CustomerSessionUseCase delegate) {
        this.delegate = delegate;
    }

    @Override
    public AuthenticatedCustomer authenticate(LoginIdentityUserCommand command, UUID correlationId) {
        return delegate.authenticate(command, correlationId);
    }

    @Override public boolean isCurrent(AuthenticatedCustomer customer) { return delegate.isCurrent(customer); }
    @Override public void recordLogout(UUID publicUserId, UUID correlationId) { delegate.recordLogout(publicUserId, correlationId); }
    @Override public void recordInvalidation(UUID publicUserId, UUID correlationId) { delegate.recordInvalidation(publicUserId, correlationId); }
}
