package com.quinnbank.core.auth.adapter.in.command;

import com.quinnbank.core.auth.adapter.in.dto.request.LoginUserRequest;
import com.quinnbank.core.auth.adapter.in.dto.response.CustomerSessionResponse;
import com.quinnbank.core.auth.adapter.in.security.CustomerSessionPrincipal;
import com.quinnbank.core.auth.adapter.in.security.SessionRequestContext;
import com.quinnbank.core.auth.adapter.in.mapper.UserHttpMapper;
import com.quinnbank.core.auth.application.port.in.CustomerSessionUseCase;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("session-auth")
@RequestMapping("/api/v1/auth")
public class CustomerSessionCommandController {
    private final CustomerSessionUseCase sessions;
    private final SessionAuthenticationStrategy sessionAuthentication;
    private final SecurityContextRepository contexts;

    public CustomerSessionCommandController(CustomerSessionUseCase sessions,
            SessionAuthenticationStrategy sessionAuthentication, SecurityContextRepository contexts) {
        this.sessions = sessions;
        this.sessionAuthentication = sessionAuthentication;
        this.contexts = contexts;
    }

    @PostMapping(path = "/login", consumes = "application/json", produces = "application/json")
    public CustomerSessionResponse login(@Valid @RequestBody LoginUserRequest body,
            HttpServletRequest request, HttpServletResponse response) {
        var customer = sessions.authenticate(UserHttpMapper.toLoginCommand(body),
                SessionRequestContext.correlationId(request));
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                CustomerSessionPrincipal.from(customer), null, List.of());
        sessionAuthentication.onAuthentication(authentication, request, response);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        return new CustomerSessionResponse(customer.publicUserId());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(Authentication authentication,
            HttpServletRequest request, HttpServletResponse response) {
        var customer = (CustomerSessionPrincipal) authentication.getPrincipal();
        new SecurityContextLogoutHandler().logout(request, response, authentication);
        sessions.recordLogout(customer.publicUserId(), SessionRequestContext.correlationId(request));
        return ResponseEntity.noContent().build();
    }
}
