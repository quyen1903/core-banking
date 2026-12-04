package com.quinnbank.core.auth.adapter.out.configuration;

import com.quinnbank.core.auth.adapter.out.persistence.session.JdbcAuthenticationAuditAdapter;
import com.quinnbank.core.auth.application.port.in.CustomerSessionUseCase;
import com.quinnbank.core.auth.application.port.out.AuthenticationAuditPort;
import com.quinnbank.core.auth.application.port.out.IdentityLoginStateWritePort;
import com.quinnbank.core.auth.application.port.out.PasswordHashingPort;
import com.quinnbank.core.auth.application.port.out.SessionIdentityReadPort;
import com.quinnbank.core.auth.application.port.out.SessionLoginDecisionPort;
import com.quinnbank.core.auth.application.service.CustomerSessionService;
import com.quinnbank.core.auth.application.service.SessionLoginDecisionService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods = false)
@Profile("session-auth")
public class CustomerSessionUseCaseConfiguration {
    @Bean
    AuthenticationAuditPort authenticationAudit(JdbcTemplate jdbc, Clock clock) {
        return new JdbcAuthenticationAuditAdapter(jdbc, clock);
    }

    @Bean
    SessionLoginDecisionPort sessionLoginDecisions(SessionIdentityReadPort identities,
            IdentityLoginStateWritePort states, AuthenticationAuditPort audit, Clock clock,
            LoginLockoutProperties lockout) {
        return new TransactionalSessionLoginDecisions(new SessionLoginDecisionService(
                identities, states, audit, clock, lockout.failureWindow(), lockout.lockDuration()));
    }

    @Bean
    CustomerSessionUseCase customerSessionUseCase(SessionIdentityReadPort identities,
            SessionLoginDecisionPort decisions, PasswordHashingPort passwords, Clock clock) {
        return new NonTransactionalCustomerSessionUseCase(new CustomerSessionService(identities, decisions, passwords, clock));
    }
}
