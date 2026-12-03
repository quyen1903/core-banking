package com.quinnbank.core.auth.adapter.in.session;

import java.io.Serializable;
import java.security.Principal;
import java.time.Instant;
import java.util.UUID;

/** The session carries no credentials, username or customer profile. */
public record SessionPrincipal(UUID publicId, long securityVersion, long credentialVersion, Instant issuedAt)
        implements Principal, Serializable {
    private static final long serialVersionUID = 1L;

    @Override
    public String getName() { return publicId.toString(); }
}
