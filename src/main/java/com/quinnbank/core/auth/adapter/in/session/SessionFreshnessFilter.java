package com.quinnbank.core.auth.adapter.in.session;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import com.quinnbank.core.auth.application.port.out.AuthAuditPort;
import com.quinnbank.core.auth.application.port.out.SessionIdentityPort;
import com.quinnbank.core.auth.domain.enums.IdentityOwnerType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.transaction.TransactionException;
import org.springframework.web.filter.OncePerRequestFilter;

/** Runs inside the security chain before deciding permissions, including for future protected routes. */
final class SessionFreshnessFilter extends OncePerRequestFilter {
    private static final Duration MAX_LIFETIME = Duration.ofHours(8);
    private final SessionIdentityPort identities;
    private final AuthAuditPort audit;
    private final Clock clock;
    private final SecurityContextLogoutHandler logout;

    SessionFreshnessFilter(SessionIdentityPort identities, AuthAuditPort audit, Clock clock, SecurityContextLogoutHandler logout) {
        this.identities = identities;
        this.audit = audit;
        this.clock = clock;
        this.logout = logout;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // Permit revocation even when the identity has changed or its table is unavailable.
        return "POST".equals(request.getMethod()) && "/api/v1/auth/logout".equals(request.getServletPath());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof SessionPrincipal p) {
            try {
                if (!clock.instant().isBefore(p.issuedAt().plus(MAX_LIFETIME))
                        || !identities.isCurrent(p.publicId(), p.securityVersion(), p.credentialVersion())) {
                    logout.logout(request, response, auth);
                    audit.record(AuthAuditPort.Event.SESSION_REVOKED, IdentityOwnerType.CUSTOMER, p.publicId());
                    response.setStatus(401);
                    return;
                }
            } catch (DataAccessException | TransactionException unavailable) {
                response.setStatus(503);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
