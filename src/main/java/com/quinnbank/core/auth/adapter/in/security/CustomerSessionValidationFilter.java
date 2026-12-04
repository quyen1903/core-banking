package com.quinnbank.core.auth.adapter.in.security;

import com.quinnbank.core.auth.application.port.in.CustomerSessionUseCase;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.transaction.TransactionException;
import org.springframework.web.filter.OncePerRequestFilter;

public final class CustomerSessionValidationFilter extends OncePerRequestFilter {
    private final CustomerSessionUseCase sessions;
    private final SessionErrorWriter errors;

    public CustomerSessionValidationFilter(CustomerSessionUseCase sessions, SessionErrorWriter errors) {
        this.sessions = sessions;
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof CustomerSessionPrincipal customer) {
            try {
                if (!sessions.isCurrent(customer.snapshot())) {
                    new SecurityContextLogoutHandler().logout(request, response, authentication);
                    sessions.recordInvalidation(customer.publicUserId(), SessionRequestContext.correlationId(request));
                    errors.write(request, response, 401, "SESSION_EXPIRED", "Please sign in again.");
                    return;
                }
            } catch (DataAccessException | TransactionException failure) {
                // A failed authoritative check must never allow the protected request to proceed.
                errors.write(request, response, 503, "AUTH_UNAVAILABLE", "Sign-in service is unavailable.");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
