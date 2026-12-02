package com.quinnbank.core.auth.application;

import com.quinnbank.core.auth.application.command.RegisterIdentityUserCommand;
import com.quinnbank.core.auth.application.port.out.IdentityCredentialWritePort;
import com.quinnbank.core.auth.application.port.out.IdentityLoginStateWritePort;
import com.quinnbank.core.auth.application.port.out.IdentityUserWritePort;
import com.quinnbank.core.auth.application.port.out.PasswordHashingPort;
import com.quinnbank.core.auth.application.service.AuthCommandService;
import com.quinnbank.core.auth.domain.enums.IdentityOwnerType;
import com.quinnbank.core.auth.domain.enums.IdentityStatus;
import com.quinnbank.core.auth.domain.model.IdentityCredential;
import com.quinnbank.core.auth.domain.model.IdentityLoginState;
import com.quinnbank.core.auth.domain.model.IdentityUser;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AuthCommandServiceTest {
    /**
     * three mocked dependencies of the service under test.
     * Not connect to postgres, not connected to any other service, no real password hashing.
     * Only testing the logic of the service itself, not the dependencies.
     * This is the purpose of hexagon architecture, to isolate the service from its dependencies and test it in isolation.
     */
    private final IdentityUserWritePort users =mock(IdentityUserWritePort.class);
    private final IdentityCredentialWritePort credentials =mock(IdentityCredentialWritePort.class);
    private final IdentityLoginStateWritePort loginStates = mock(IdentityLoginStateWritePort.class);
    private final PasswordHashingPort hashing =mock(PasswordHashingPort.class);

    //the real dependency
    private final AuthCommandService service = new AuthCommandService(users, credentials, loginStates, hashing);


    /**
     * Test that the service correctly hashes the password and saves the user and credential.
     * The test uses a mocked hashing service that returns a placeholder string for the encoded password.
     */
    @Test
    void registrationStoresEncodedPasswordForTheCreatedUser() {
        // Arrange
        var command = command();

        // Mock the hashing service to return a placeholder string for the encoded password
        when(hashing.encode(command.password()))
            .thenReturn("encoded-placeholder-for-unit-test");

        // Act
        service.register(command);

        //get the object which was passed to save method.
        var userCaptor = ArgumentCaptor.forClass(IdentityUser.class);
        var credentialCaptor = ArgumentCaptor.forClass(IdentityCredential.class);
        var stateCaptor = ArgumentCaptor.forClass(IdentityLoginState.class);

        verify(users).save(userCaptor.capture());
        verify(credentials).save(credentialCaptor.capture());
        verify(loginStates).save(stateCaptor.capture());

        IdentityUser user = userCaptor.getValue();
        IdentityCredential credential = credentialCaptor.getValue();

        //prove that credential is linked to the user and that the password is hashed.
        assertThat(user.getUsername()).isEqualTo("synthetic.user");
        assertThat(user.getOwnerId()).isEqualTo(command.ownerId());
        assertThat(credential.getUserId()).isEqualTo(user.getId());
        assertThat(credential.getPasswordHash())
            .isEqualTo("encoded-placeholder-for-unit-test")
            .isNotEqualTo(command.password());
        assertThat(stateCaptor.getValue().getUserId()).isEqualTo(user.getId());
        assertThat(stateCaptor.getValue().getVersion()).isNull();
    }

    @Test
    void wrongPasswordRecordsOneFailureForTheIdentity() {
        var user = existingUser();

        assertThatThrownBy(() -> service.login(user.getUsername(), "local-only-wrong"))
            .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid username or password");

        verify(loginStates).recordFailedAttempt(user.getId());
        verify(loginStates, never()).save(any());
    }

    @Test
    void correctPasswordSavesSuccessfulLoginWithTheObservedVersion() {
        var user = existingUser();
        when(hashing.matches("local-only-password", "local-only-hash")).thenReturn(true);

        var result = service.login(user.getUsername(), "local-only-password");

        assertThat(result.publicUserId()).isEqualTo(user.getPublicId());
        var stateCaptor = ArgumentCaptor.forClass(IdentityLoginState.class);
        verify(loginStates).save(stateCaptor.capture());
        var state = stateCaptor.getValue();
        assertThat(state.getUserId()).isEqualTo(user.getId());
        assertThat(state.getVersion()).isEqualTo(2L);
        assertThat(state.getFailedAttempts()).isZero();
        assertThat(state.getFailureWindowStartedAt()).isNull();
        assertThat(state.getLockedUntil()).isNull();
        assertThat(state.getLastAuthenticatedAt()).isNotNull().isEqualTo(state.getUpdatedAt());
        verify(loginStates, never()).recordFailedAttempt(any());
    }

    @Test
    void unknownUsernameDoesNotCreateOrIncrementState() {
        assertThatThrownBy(() -> service.login("unknown.synthetic", "local-only-wrong"))
            .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid username or password");

        verifyNoInteractions(loginStates, credentials, hashing);
    }

    @Test
    void aFailedCounterWriteRemainsAnInternalFailure() {
        var user = existingUser();
        var failure = new IllegalStateException("Synthetic write failure");
        doThrow(failure).when(loginStates).recordFailedAttempt(user.getId());

        assertThatThrownBy(() -> service.login(user.getUsername(), "local-only-wrong")).isSameAs(failure);
    }

    @Test
    void aConflictingSuccessWriteDoesNotReturnLoginSuccessOrRetryStaleState() {
        var user = existingUser();
        when(hashing.matches("local-only-password", "local-only-hash")).thenReturn(true);
        var conflict = new IdentityLoginStateConflictException();
        when(loginStates.save(any())).thenThrow(conflict);

        assertThatThrownBy(() -> service.login(user.getUsername(), "local-only-password"))
            .isSameAs(conflict);
        verify(loginStates).save(any());
        verify(loginStates, never()).recordFailedAttempt(any());
    }

    @Test
    void aMissingLoginStateIsRejectedInsteadOfRecreated() {
        var user = existingUser();
        when(loginStates.findByUserId(user.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login(user.getUsername(), "local-only-password"))
            .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid username or password");
        verifyNoInteractions(hashing);
        verify(loginStates, never()).save(any());
    }

    @Test
    void anActiveLockIsNotClearedByLogin() {
        var user = existingUser();
        var now = Instant.now();
        when(loginStates.findByUserId(user.getId())).thenReturn(Optional.of(
            IdentityLoginState.restore(user.getId(), 6, now.minusSeconds(60), now,
                now.plusSeconds(900), null, now.minusSeconds(3600), now, 3L)));

        assertThatThrownBy(() -> service.login(user.getUsername(), "local-only-password"))
            .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(hashing);
        verify(loginStates, never()).save(any());
    }

    private IdentityUser existingUser() {
        var now = Instant.now();
        var user = IdentityUser.restore(UUID.randomUUID(), UUID.randomUUID(), "synthetic.user",
            IdentityOwnerType.CUSTOMER, UUID.randomUUID(), IdentityStatus.ACTIVE, 1L, now, now, 0L);
        when(users.existsByUsernameNormalized(user.getUsername())).thenReturn(true);
        when(users.findByUsernameNormalized(user.getUsername())).thenReturn(Optional.of(user));
        when(credentials.findByUserId(user.getId())).thenReturn(Optional.of(
            IdentityCredential.create(user.getId(), user.getPublicId(), "local-only-hash", false)));
        when(loginStates.findByUserId(user.getId())).thenReturn(Optional.of(
            IdentityLoginState.restore(user.getId(), 1, now.minusSeconds(60), now.minusSeconds(60),
                null, null, now.minusSeconds(3600), now.minusSeconds(60), 2L)));
        return user;
    }

    /**
     * Test that the service does not hash or save anything when a user with a duplicate username is registered.
     */
    @Test
    void duplicateUsernameDoesNotHashOrSaveAnything() {
        // Arrange
        when(users.existsByUsernameNormalized("synthetic.user"))
            .thenReturn(true);

        // Act + Assert
        assertThatThrownBy(() -> service.register(command()))
            .isInstanceOf(IllegalArgumentException.class);

        verify(users, never()).save(any(IdentityUser.class));
        verifyNoInteractions(hashing, credentials);
    }

    private static RegisterIdentityUserCommand command() {
        return new RegisterIdentityUserCommand(
            " Synthetic.User ",
            "local-only-password",
            IdentityOwnerType.CUSTOMER,
            UUID.fromString("00000000-0000-0000-0000-000000000123")
        );
    }
}
