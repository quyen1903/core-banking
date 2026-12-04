package com.quinnbank.core.auth.adapter.in.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;

public final class SessionRequestContext {
    private static final String ATTRIBUTE = SessionRequestContext.class.getName();

    private SessionRequestContext() {
    }

    public static UUID correlationId(HttpServletRequest request) {
        if (request.getAttribute(ATTRIBUTE) instanceof UUID id) {
            return id;
        }
        UUID id = UUID.randomUUID();
        request.setAttribute(ATTRIBUTE, id);
        return id;
    }
}
