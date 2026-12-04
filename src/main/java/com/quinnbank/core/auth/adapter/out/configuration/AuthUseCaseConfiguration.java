package com.quinnbank.core.auth.adapter.out.configuration;

import com.quinnbank.core.auth.application.port.out.IdentityLoginStateWritePort;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import com.quinnbank.core.auth.application.port.out.LoginCompletionPort;

import com.quinnbank.core.auth.application.port.in.CommandAuthUseCase;
import com.quinnbank.core.auth.application.port.out.IdentityCredentialWritePort;
import com.quinnbank.core.auth.application.port.out.IdentityUserWritePort;
import com.quinnbank.core.auth.application.port.out.PasswordHashingPort;
import com.quinnbank.core.auth.application.service.AuthCommandService;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LoginLockoutProperties.class)
public class AuthUseCaseConfiguration {
    @Bean
    CommandAuthUseCase commandAuthUseCase(
        IdentityUserWritePort identityUser,
        IdentityCredentialWritePort identityCredential,
        IdentityLoginStateWritePort identityLoginStateWritePort,
        PasswordHashingPort passwordHashing,
        LoginCompletionPort completion
    ) {
        return new TransactionalCommandAuthUseCase(new AuthCommandService(identityUser, identityCredential,
            identityLoginStateWritePort, passwordHashing, completion));
    }

    @Bean
    @Profile("!session-auth")
    LoginCompletionPort passwordOnlyCompletion(IdentityLoginStateWritePort states) {
        return (state, verified) -> states.save(state);
    }
}
