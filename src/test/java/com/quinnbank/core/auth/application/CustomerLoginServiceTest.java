
package com.quinnbank.core.auth.application;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.quinnbank.core.auth.application.IdentityLoginStateConflictException;

import com.quinnbank.core.auth.application.command.LoginIdentityUserCommand;
import com.quinnbank.core.auth.application.port.out.IdentityCredentialWritePort;
import com.quinnbank.core.auth.application.port.out.IdentityLoginStateWritePort;
import com.quinnbank.core.auth.application.port.out.IdentityUserWritePort;
import com.quinnbank.core.auth.application.port.out.PasswordHashingPort;
import com.quinnbank.core.auth.application.port.out.SessionIdentityReadPort;
import com.quinnbank.core.auth.application.result.AuthenticatedCustomer;
import com.quinnbank.core.auth.application.result.SessionIdentity;
import com.quinnbank.core.auth.application.service.CustomerLoginService;
import com.quinnbank.core.auth.domain.model.IdentityUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import static org.mockito.Mockito.mock;

public class CustomerLoginServiceTest {

    private final IdentityUserWritePort users =mock(IdentityUserWritePort.class);
    private final PasswordHashingPort hashing =mock(PasswordHashingPort.class);
    private final SessionIdentityReadPort session = mock(SessionIdentityReadPort.class);

    private final CustomerLoginService service = new CustomerLoginService(hashing, session);


    @Test
    void testUserNotFound() {
        // Arrange
        LoginIdentityUserCommand usernameThatNotExisted  = new LoginIdentityUserCommand("quyendeptraikhongtontai", "dummiepassword");
        var id = correlationId();        
        
        // Act
        when(session.findByUsername(IdentityUser.normalizeUsername(usernameThatNotExisted.username()))).thenReturn(Optional.empty());
        // Assert
        assertThrows(LoginRejectedException.class, ()->service.authenticate(usernameThatNotExisted, id), "test username not found"); 
    }

    @Test
    void testWrongPassword() {
        // Arrange
        var command = command();
        // Act
        // Assert
    }

    @Test
    void testUserLocked() {
        // Arrange
        var command = command();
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

    

    // private AuthenticatedCustomer emptyUsername(
    //     LoginIdentityUserCommand command, 
    //     UUID correlationId
    // ) {
    //     return service.authenticate(command, correlationId);
    // }

}
