package com.quinnbank.core.auth.application.service;

import com.quinnbank.core.auth.application.command.RegisterIdentityUserCommand;
import com.quinnbank.core.auth.application.port.in.CommandAuthUseCase;
import com.quinnbank.core.auth.application.port.out.IdentityCredentialWritePort;
import com.quinnbank.core.auth.application.port.out.IdentityLoginStateWritePort;
import com.quinnbank.core.auth.application.port.out.IdentityUserWritePort;
import com.quinnbank.core.auth.application.port.out.PasswordHashingPort;
import com.quinnbank.core.auth.application.result.RegisterIdentityUserResult;
import com.quinnbank.core.auth.domain.model.IdentityCredential;
import com.quinnbank.core.auth.domain.model.IdentityLoginState;
import com.quinnbank.core.auth.domain.model.IdentityUser;

public final class AuthCommandService implements CommandAuthUseCase {
    private final IdentityUserWritePort identityUserWritePort;
    private final IdentityCredentialWritePort  identityCredentialWritePort;
    private final IdentityLoginStateWritePort identityLoginStateWritePort;
    private final PasswordHashingPort passwordHashingPort;

    public AuthCommandService(
        IdentityUserWritePort identityUserWritePort,
        IdentityCredentialWritePort identityCredentialWritePort,
        IdentityLoginStateWritePort identityLoginStateWritePort,
        PasswordHashingPort passwordHashingPort
    ) {
        this.identityUserWritePort = identityUserWritePort;
        this.identityCredentialWritePort = identityCredentialWritePort;
        this.identityLoginStateWritePort = identityLoginStateWritePort;
        this.passwordHashingPort = passwordHashingPort;
    }

    /**
     * Registers a new identity user.
     *
     * @param command the registration command
     * @return the registration result
     *
     * 1 Normalize and validate username
     * 2 Check if username is already in use
     * 3 Call IdentityUser.create(...) to create identity
     * 4 Hash password using password encoder
     * 5 Create credential containing password hash
     * 6 Save identity, credential and audit in the same transaction
     * 7 Return safe result to client
     */
    @Override
    public RegisterIdentityUserResult register(RegisterIdentityUserCommand command) {
        // Registration logic here
        //1 Normalize and validate usernames
        String normalizedUsername = IdentityUser.normalizeUsername(command.username());

        //2 Check if username is already in use
        if (normalizedUsername == null || identityUserWritePort.existsByUsernameNormalized(normalizedUsername)) {
            throw new IllegalArgumentException("Username is required");
        }

        //3 Call IdentityUser.create(...) to create identity
        IdentityUser identityUser = IdentityUser.create(normalizedUsername, command.ownerType(), command.ownerId());

        //4 Hash password using password encoder
        String passwordHash = passwordHashingPort.encode(command.password());

        //5 Create credential containing password hash and login state
        IdentityCredential credential = IdentityCredential.create(identityUser.getId(), identityUser.getPublicId(), passwordHash, false);
        IdentityLoginState loginState = IdentityLoginState.create(identityUser.getId());

        //6 Save identity, credential and audit in the same transaction
        identityUserWritePort.save(identityUser);
        identityCredentialWritePort.save(credential);
        identityLoginStateWritePort.save(loginState);
        
        return new RegisterIdentityUserResult(identityUser.getPublicId(), identityUser.getStatus());
    }

}
