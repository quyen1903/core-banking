
package com.quinnbank.core.auth.application;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import javax.security.auth.login.LoginException;

import org.junit.jupiter.api.Test;

import com.quinnbank.core.auth.application.command.LoginIdentityUserCommand;
import com.quinnbank.core.auth.application.port.out.IdentityUserWritePort;
import com.quinnbank.core.auth.application.port.out.PasswordHashingPort;
import com.quinnbank.core.auth.application.port.out.SessionIdentityReadPort;
import com.quinnbank.core.auth.application.result.SessionIdentity;
import com.quinnbank.core.auth.application.service.CustomerLoginService;
import com.quinnbank.core.auth.domain.enums.IdentityOwnerType;
import com.quinnbank.core.auth.domain.enums.IdentityStatus;
import com.quinnbank.core.auth.domain.model.IdentityCredential;
import com.quinnbank.core.auth.domain.model.IdentityLoginState;
import com.quinnbank.core.auth.domain.model.IdentityUser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;


public class CustomerLoginServiceTest {

    private final IdentityUserWritePort users =mock(IdentityUserWritePort.class);
    private final PasswordHashingPort password =mock(PasswordHashingPort.class);
    private final SessionIdentityReadPort session = mock(SessionIdentityReadPort.class);

    private final CustomerLoginService service = new CustomerLoginService(password, session);


    @Test
    void testUserNotFound() {
        // Arrange
        LoginIdentityUserCommand command  = command("quyendeptraikhongtontai", "dummiepassword");
        var id = correlationId();        
        when(session.findByUsername(IdentityUser.normalizeUsername(command.username()))).thenReturn(Optional.empty());

        // Act
        var exception =assertThrows(LoginRejectedException.class, ()->service.authenticate(command, id), "test username not found");
        // Assert
        assertEquals(LoginRejectedException.Reason.INVALID_CREDENTIALS, exception.reason());
        verify(password).matches("dummiepassword", "stored-hash");
        verify(session).findByUsername(IdentityUser.normalizeUsername(command.username()));
    }

    @Test
    void testWrongPassword() {
        // Arrange
        LoginIdentityUserCommand command  = command();
        var id = correlationId();
        activeCustomer();
        when(password.matches(command.password(), activeCustomer().credential().getPasswordHash())).thenReturn(true,true);
        // Act
        var exception =assertThrows(LoginRejectedException.class, ()->service.authenticate(command, id), "test username not found");

        // Assert

        assertEquals(LoginRejectedException.Reason.INVALID_CREDENTIALS, exception.reason());
        verify(password).matches(command.password(),activeCustomer().credential().getPasswordHash());
        verify(session).findByUsername(IdentityUser.normalizeUsername(command.username()));
  

    }

    @Test
    void thuNghiemDummyHash() {
        var argon2 = new com.quinnbank.core.auth.adapter.out.configuration.SpringPasswordHashingAdapter();
        String dummy = argon2.encode("local-only-nonexistent-identity");

        System.out.println(argon2.matches("abc123", dummy));
        System.out.println(argon2.matches("local-only-nonexistent-identity", dummy));
    }

    @Test
    void testUserLocked() {
        // Arrange
        // Act
        // Assert
    } 

    @Test
    void testUserNotActive() {
        // Arrange
        var command = command();
        // Act
        // Assert
    }

    @Test
    void testReturnMessage() {
        // Arrange
        var command = command();
        // Act
        // Assert
    }

    @Test
    void testUsernameEmpty() {
        // Arrange
        LoginIdentityUserCommand nullUsernameCommand  = new LoginIdentityUserCommand(null, "dummiepassword");

        var id = correlationId();
        // Act
        // Assert
        assertThrows(LoginRejectedException.class,()-> service.authenticate(nullUsernameCommand , id),"test missing username");
    }

    @Test
    void testLoginSuccess() {
        // Arrange
        // var command = command();
        // Act

        // Assert
    }

    private static LoginIdentityUserCommand command() {
        return command(null, null);   // falls back to the defaults
    }

    private static LoginIdentityUserCommand command(String username, String password){
        return new LoginIdentityUserCommand(
            Objects.requireNonNullElse(username, "quyendeptrai"),
            Objects.requireNonNullElse(password, "dummiepassword")
        );
    }

    private static UUID correlationId(){
        return  UUID.fromString("baeab6b6-b6b8-4058-8bd6-3f259315d6b2");
    }

    /** Synthetic customer: ACTIVE, not locked, no forced password change. Username matches command(). */
    private static SessionIdentity activeCustomer() {
        UUID userId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID publicId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID ownerId = UUID.fromString("00000000-0000-0000-0000-000000000003");
        Instant createdAt = Instant.parse("2026-01-01T00:00:00Z");

        IdentityUser user = IdentityUser.restore(
            userId,
            publicId,
            "quyendeptrai",
            IdentityOwnerType.CUSTOMER,
            ownerId,
            IdentityStatus.ACTIVE,
            1L,         // securityVersion
            createdAt,
            createdAt,  // updatedAt
            0L          // version
        );

        IdentityCredential credential = IdentityCredential.restore(
            userId,
            publicId,
            "stored-hash",
            createdAt,  // passwordChangedAt
            false,      // mustChangePassword
            createdAt,
            createdAt,  // updatedAt
            0L          // version
        );

        IdentityLoginState loginState = IdentityLoginState.restore(
            userId,
            0,          // failedAttempts
            null,       // failureWindowStartedAt
            null,       // lastFailedAt
            null,       // lockedUntil
            null,       // lastAuthenticatedAt
            createdAt,
            createdAt,  // updatedAt
            0L          // version
        );

        return new SessionIdentity(user, credential, loginState);
    }

}
