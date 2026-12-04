package com.quinnbank.core.auth.adapter.in.security;

import com.quinnbank.core.auth.application.result.AuthenticatedCustomer;
import java.io.Serializable;
import java.security.Principal;
import java.time.Instant;
import java.util.UUID;

/** Only these minimal fields, never a credential or JPA entity, enter Spring Session. */
public record CustomerSessionPrincipal(UUID identityId, UUID publicUserId, long securityVersion,
        long credentialVersion, Instant authenticatedAt) implements Principal, Serializable {
    public static CustomerSessionPrincipal from(AuthenticatedCustomer customer) {
        return new CustomerSessionPrincipal(customer.identityId(), customer.publicUserId(),
                customer.securityVersion(), customer.credentialVersion(), customer.authenticatedAt());
    }

    public AuthenticatedCustomer snapshot() {
        return new AuthenticatedCustomer(identityId, publicUserId, securityVersion, credentialVersion, authenticatedAt);
    }

    @Override
    public String getName() {
        return publicUserId.toString();
    }
}
