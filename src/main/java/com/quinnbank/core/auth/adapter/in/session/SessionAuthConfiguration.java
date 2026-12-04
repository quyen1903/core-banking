package com.quinnbank.core.auth.adapter.in.session;

import java.time.Clock;
import com.quinnbank.core.auth.application.port.out.AuthAuditPort;
import com.quinnbank.core.auth.application.port.out.SessionIdentityPort;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.session.jdbc.config.annotation.web.http.EnableJdbcHttpSession;
import org.springframework.session.web.http.DefaultCookieSerializer;

@Configuration(proxyBeanMethods = false)
@Profile("session-auth")
@EnableJdbcHttpSession(maxInactiveIntervalInSeconds = 900)
public class SessionAuthConfiguration {
    @Bean
    HttpSessionSecurityContextRepository sessionContexts() {
        var contexts = new HttpSessionSecurityContextRepository();
        contexts.setDisableUrlRewriting(true);
        return contexts;
    }

    @Bean
    HttpSessionCsrfTokenRepository sessionCsrfTokens() { return new HttpSessionCsrfTokenRepository(); }

    @Bean
    SecurityContextLogoutHandler sessionLogoutHandler(HttpSessionSecurityContextRepository contexts) {
        var handler = new SecurityContextLogoutHandler();
        handler.setSecurityContextRepository(contexts);
        return handler;
    }

    @Bean
    DefaultCookieSerializer cookieSerializer() {
        var cookie = new DefaultCookieSerializer();
        cookie.setCookieName("SESSION");
        cookie.setCookiePath("/");
        cookie.setUseSecureCookie(true);
        cookie.setUseHttpOnlyCookie(true);
        cookie.setSameSite("Lax");
        return cookie;
    }

    @Bean
    SecurityFilterChain sessionSecurity(HttpSecurity http, Environment environment,
            HttpSessionSecurityContextRepository contexts, HttpSessionCsrfTokenRepository csrfTokens,
            SessionIdentityPort identities, AuthAuditPort audit, Clock clock, SecurityContextLogoutHandler logoutHandler) throws Exception {
        if (environment.acceptsProfiles(Profiles.of("prod", "production", "pre-prod", "staging", "uat", "qa"))) {
            throw new IllegalStateException("The session-auth customer pilot cannot run under a deployment profile");
        }
        return http
            .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens))
            .securityContext(ctx -> ctx.securityContextRepository(contexts).requireExplicitSave(true))
            .requestCache(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)
            .logout(AbstractHttpConfigurer::disable) // Explicit CSRF-protected POST records the audit event.
            .addFilterBefore(new SessionFreshnessFilter(identities, audit, clock, logoutHandler), AuthorizationFilter.class)
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((req, res, ex) -> res.setStatus(401))
                .accessDeniedHandler((req, res, ex) -> res.setStatus(403)))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").anonymous()
                .requestMatchers(HttpMethod.GET, "/api/v1/auth/me").hasAuthority("SESSION_SELF")
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/logout").hasAuthority("SESSION_SELF")
                .anyRequest().denyAll())
            .build();
    }
}
