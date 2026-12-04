package com.quinnbank.core.auth.adapter.out.configuration;

import com.quinnbank.core.auth.adapter.in.security.CustomerSessionPrincipal;
import com.quinnbank.core.auth.adapter.in.security.CustomerSessionValidationFilter;
import com.quinnbank.core.auth.adapter.in.security.SessionErrorWriter;
import com.quinnbank.core.auth.adapter.in.security.SessionRequestLimitFilter;
import com.quinnbank.core.auth.application.port.in.CustomerSessionUseCase;
import java.time.Clock;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@Profile("session-auth")
public class CustomerSessionSecurityConfiguration {
    @Bean
    CsrfTokenRepository sessionCsrfTokenRepository() {
        return new HttpSessionCsrfTokenRepository();
    }

    @Bean
    SecurityContextRepository sessionSecurityContextRepository() {
        var repository = new HttpSessionSecurityContextRepository();
        repository.setDisableUrlRewriting(true);
        return repository;
    }

    @Bean
    SessionAuthenticationStrategy sessionAuthenticationStrategy(CsrfTokenRepository csrf) {
        return new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(), new CsrfAuthenticationStrategy(csrf)));
    }

    @Bean
    SecurityFilterChain customerSessionSecurityFilterChain(HttpSecurity http, Environment environment,
            CsrfTokenRepository csrf, SecurityContextRepository contexts, CustomerSessionUseCase sessions,
            ObjectMapper json, Clock clock) throws Exception {
        if (environment.acceptsProfiles(Profiles.of("local | dev | test | qa | uat | staging | pre-prod | prod"))) {
            throw new IllegalStateException("The session-auth pilot must run as an isolated profile.");
        }
        String address = environment.getProperty("server.address");
        if (!"127.0.0.1".equals(address) && !"::1".equals(address)) {
            throw new IllegalStateException("The session-auth pilot requires a loopback server.address.");
        }
        var errors = new SessionErrorWriter(json);
        return http
                .csrf(config -> config.csrfTokenRepository(csrf))
                .securityContext(config -> config.securityContextRepository(contexts).requireExplicitSave(true))
                .sessionManagement(config -> config.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").anonymous()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/me").access((authentication, context) ->
                                new AuthorizationDecision(authentication.get().isAuthenticated()
                                        && authentication.get().getPrincipal() instanceof CustomerSessionPrincipal))
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/logout").access((authentication, context) ->
                                new AuthorizationDecision(authentication.get().isAuthenticated()
                                        && authentication.get().getPrincipal() instanceof CustomerSessionPrincipal))
                        .anyRequest().denyAll())
                .exceptionHandling(config -> config
                        .authenticationEntryPoint((request, response, failure) -> errors.write(
                                request, response, 401, "AUTHENTICATION_REQUIRED", "Please sign in."))
                        .accessDeniedHandler((request, response, failure) -> errors.write(
                                request, response, 403, "ACCESS_DENIED", "The request is not permitted.")))
                .addFilterBefore(new SessionRequestLimitFilter(clock, errors), CsrfFilter.class)
                .addFilterBefore(new CustomerSessionValidationFilter(sessions, errors), AuthorizationFilter.class)
                .build();
    }
}
