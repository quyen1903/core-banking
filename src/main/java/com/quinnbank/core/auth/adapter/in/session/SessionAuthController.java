package com.quinnbank.core.auth.adapter.in.session;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import com.quinnbank.core.auth.application.IdentityLoginStateConflictException;
import com.quinnbank.core.auth.application.LoginRejectedException;
import com.quinnbank.core.auth.application.port.in.CommandAuthUseCase;
import com.quinnbank.core.auth.application.port.out.AuthAuditPort;
import com.quinnbank.core.auth.application.port.out.AuthAuditPort.Event;
import com.quinnbank.core.auth.application.result.LoginIdentityUserResult;
import com.quinnbank.core.auth.domain.enums.IdentityOwnerType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@Profile("session-auth")
public class SessionAuthController {
    private final CommandAuthUseCase auth;
    private final AuthAuditPort audit;
    private final Clock clock;
    private final HttpSessionSecurityContextRepository contexts;
    private final ChangeSessionIdAuthenticationStrategy rotateId = new ChangeSessionIdAuthenticationStrategy();
    private final CsrfAuthenticationStrategy rotateCsrf;
    private final SecurityContextLogoutHandler logout;

    public SessionAuthController(CommandAuthUseCase auth, AuthAuditPort audit, SecurityContextLogoutHandler logout,
            Clock clock, HttpSessionSecurityContextRepository contexts, HttpSessionCsrfTokenRepository csrfTokens) {
        this.auth = auth;
        this.audit = audit;
        this.logout = logout;
        this.clock = clock;
        this.contexts = contexts;
        this.rotateCsrf = new CsrfAuthenticationStrategy(csrfTokens);
    }

    record Credentials(@NotBlank @Size(max = 100) String username, @NotBlank @Size(max = 1024) String password) {
        @Override public String toString() { return "Credentials[redacted]"; }
    }
    record CsrfResponse(String headerName, String token) {}
    record Me(UUID publicUserId) {}
    record ErrorCode(String code) {}

    @GetMapping("/csrf")
    CsrfResponse csrf(CsrfToken token) {
        return new CsrfResponse(token.getHeaderName(), token.getToken());
    }

    @PostMapping(value = "/login", consumes = "application/json")
    ResponseEntity<?> login(@Valid @RequestBody Credentials credentials, HttpServletRequest request, HttpServletResponse response) {
        LoginIdentityUserResult result;
        try {
            result = auth.login(credentials.username(), credentials.password());
        } catch (LoginRejectedException | IdentityLoginStateConflictException rejected) {
            audit.record(Event.LOGIN_REJECTED, null, null);
            return ResponseEntity.status(401).body(new ErrorCode("LOGIN_REJECTED"));
        }
        if (result.nextStep() != LoginIdentityUserResult.NextStep.AUTHENTICATED) {
            Event event = switch (result.nextStep()) {
                case MFA_REQUIRED -> Event.MFA_REQUIRED;
                case PASSWORD_CHANGE_REQUIRED -> Event.PASSWORD_CHANGE_REQUIRED;
                default -> throw new IllegalStateException("Unrecognized authentication outcome");
            };
            audit.record(event, result.ownerType(), result.publicUserId());
            return ResponseEntity.status(403).body(new ErrorCode(event.name()));
        }

        var principal = new SessionPrincipal(result.publicUserId(), result.securityVersion(), result.credentialVersion(), clock.instant());
        var authentication = UsernamePasswordAuthenticationToken.authenticated(principal, null,
            List.of(new SimpleGrantedAuthority("SESSION_SELF")));
        rotateId.onAuthentication(authentication, request, response);
        rotateCsrf.onAuthentication(authentication, request, response);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        contexts.saveContext(context, request, response);
        SecurityContextHolder.setContext(context);
        return ResponseEntity.ok(new Me(principal.publicId()));
    }

    @GetMapping("/me")
    Me me(@AuthenticationPrincipal SessionPrincipal principal) {
        return new Me(principal.publicId());
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logout(@AuthenticationPrincipal SessionPrincipal principal, HttpServletRequest request, HttpServletResponse response) {
        invalidate(request, response);
        audit.record(Event.LOGOUT, IdentityOwnerType.CUSTOMER, principal.publicId());
        return ResponseEntity.noContent().build();
    }

    private void invalidate(HttpServletRequest request, HttpServletResponse response) {
        logout.logout(request, response, SecurityContextHolder.getContext().getAuthentication());
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    ResponseEntity<ErrorCode> unavailable() {
        return ResponseEntity.status(503).body(new ErrorCode("AUTH_UNAVAILABLE"));
    }
}
