package com.quinnbank.core.auth.adapter.in.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.concurrent.Semaphore;
import org.springframework.web.filter.OncePerRequestFilter;

/** Bounded, process-local abuse control for the loopback-only pilot; no client identifiers are retained. */
public final class SessionRequestLimitFilter extends OncePerRequestFilter {
    private final Clock clock;
    private final SessionErrorWriter errors;
    private final Semaphore passwordChecks = new Semaphore(2);
    private long windowStarted;
    private int bootstrapRequests;
    private int loginRequests;

    public SessionRequestLimitFilter(Clock clock, SessionErrorWriter errors) {
        this.clock = clock;
        this.errors = errors;
        this.windowStarted = clock.millis();
    }

    private synchronized boolean allow(boolean login) {
        if (clock.millis() - windowStarted >= 60_000) {
            windowStarted = clock.millis();
            bootstrapRequests = 0;
            loginRequests = 0;
        }
        if (login) {
            return loginRequests++ < 20;
        }
        return bootstrapRequests++ < 120;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader("X-Request-Id", SessionRequestContext.correlationId(request).toString());
        boolean login = "POST".equals(request.getMethod()) && "/api/v1/auth/login".equals(request.getServletPath());
        boolean bootstrap = "GET".equals(request.getMethod()) && "/api/v1/auth/csrf".equals(request.getServletPath());
        if (login && request.getContentLengthLong() > BoundedLoginRequest.MAX_BYTES) {
            errors.write(request, response, 413, "REQUEST_TOO_LARGE", "The sign-in request is too large.");
            return;
        }
        if ((login || bootstrap) && !allow(login)) {
            reject(request, response);
            return;
        }
        if (login && !passwordChecks.tryAcquire()) {
            reject(request, response);
            return;
        }
        try {
            chain.doFilter(login ? new BoundedLoginRequest(request) : request, response);
        } finally {
            if (login) {
                passwordChecks.release();
            }
        }
    }

    private void reject(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Retry-After", "60");
        errors.write(request, response, 429, "RATE_LIMITED", "Please wait before trying again.");
    }
}
