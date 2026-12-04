package com.quinnbank.core.auth.application;

import com.quinnbank.core.auth.application.SessionLoginRejectedException.Reason;
import com.quinnbank.core.auth.application.command.LoginIdentityUserCommand;
import com.quinnbank.core.auth.application.port.out.PasswordHashingPort;
import com.quinnbank.core.auth.application.port.out.SessionIdentityReadPort;
import com.quinnbank.core.auth.application.port.out.SessionLoginDecisionPort;
import com.quinnbank.core.auth.application.result.AuthenticatedCustomer;
import com.quinnbank.core.auth.application.result.SessionIdentity;
import com.quinnbank.core.auth.application.service.CustomerSessionService;
import com.quinnbank.core.auth.domain.enums.IdentityOwnerType;
import com.quinnbank.core.auth.domain.enums.IdentityStatus;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.quinnbank.core.auth.application.SessionTestFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CustomerSessionServiceTest {
    private final SessionIdentityReadPort identities = mock(SessionIdentityReadPort.class);
    private final SessionLoginDecisionPort decisions = mock(SessionLoginDecisionPort.class);
    private final PasswordHashingPort passwords = mock(PasswordHashingPort.class);
    private CustomerSessionService service;

    @BeforeEach
    void setUp() {
        when(passwords.encode(anyString())).thenReturn("dummy-local-only");
        service = new CustomerSessionService(identities, decisions, passwords, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void normalizesUsernameAndReturnsOnlyAConfirmedIdentity() {
        var identity = known(customer(), true);
        var confirmed = new AuthenticatedCustomer(ID, PUBLIC_ID, 1, 0, NOW);
        when(decisions.accept(identity, CORRELATION)).thenReturn(confirmed);
        assertThat(service.authenticate(new LoginIdentityUserCommand(" Synthetic.Customer ", "local-only"), CORRELATION))
                .isSameAs(confirmed);
        verify(decisions).accept(identity, CORRELATION);
        verify(decisions, never()).reject(any(), any(), anyBoolean(), any());
    }

    @Test
    void unknownUserPerformsADummyPasswordCheckAndReturnsGenericDenial() {
        reject(Reason.INVALID_CREDENTIALS);
        verify(passwords).matches("local-only", "dummy-local-only");
        verify(decisions).reject(null, Reason.INVALID_CREDENTIALS, true, CORRELATION);
    }

    @Test
    void wrongPasswordRecordsFailureBeforeReturningDenial() {
        var identity = known(customer(), false);
        reject(Reason.INVALID_CREDENTIALS);
        verify(decisions).reject(identity, Reason.INVALID_CREDENTIALS, true, CORRELATION);
        verify(decisions, never()).accept(any(), any());
    }

    @ParameterizedTest
    @EnumSource(value = IdentityStatus.class, names = {"DISABLED", "PENDING_ACTIVATION"})
    void inactiveIdentityNeverGetsASession(IdentityStatus status) {
        known(identity(IdentityOwnerType.CUSTOMER, status, false, 1, 0, false), true);
        reject(Reason.INVALID_CREDENTIALS);
    }

    @Test
    void lockedIdentityWithCorrectPasswordIsDenied() {
        known(identity(IdentityOwnerType.CUSTOMER, IdentityStatus.ACTIVE, false, 1, 0, true), true);
        reject(Reason.INVALID_CREDENTIALS);
    }

    @Test
    void staffCannotObtainACustomerSessionEvenWithCorrectPassword() {
        known(identity(IdentityOwnerType.STAFF, IdentityStatus.ACTIVE, false, 1, 0, false), true);
        reject(Reason.MFA_REQUIRED);
        verify(decisions, never()).accept(any(), any());
    }

    @Test
    void wrongPasswordDoesNotRevealStaffOrPasswordChangeStatus() {
        known(identity(IdentityOwnerType.STAFF, IdentityStatus.ACTIVE, true, 1, 0, false), false);
        reject(Reason.INVALID_CREDENTIALS);
    }

    @Test
    void requiredPasswordChangeDoesNotGrantASession() {
        known(identity(IdentityOwnerType.CUSTOMER, IdentityStatus.ACTIVE, true, 1, 0, false), true);
        reject(Reason.PASSWORD_CHANGE_REQUIRED);
    }

    @Test
    void auditFailureIsNotConvertedToASuccessOrAnOrdinaryCredentialDenial() {
        var identity = known(customer(), false);
        doThrow(new IllegalStateException("synthetic audit outage"))
                .when(decisions).reject(identity, Reason.INVALID_CREDENTIALS, true, CORRELATION);
        assertThatThrownBy(() -> service.authenticate(command(), CORRELATION)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void authoritativeStateIsRecheckedOnEachSessionRead() {
        when(identities.findById(ID)).thenReturn(Optional.of(customer()),
                Optional.of(identity(IdentityOwnerType.CUSTOMER, IdentityStatus.ACTIVE, false, 2, 0, false)));
        var session = new AuthenticatedCustomer(ID, PUBLIC_ID, 1, 0, NOW);
        assertThat(service.isCurrent(session)).isTrue();
        assertThat(service.isCurrent(session)).isFalse();
    }

    @Test
    void credentialChangeRevokesSession() {
        when(identities.findById(ID)).thenReturn(Optional.of(
                identity(IdentityOwnerType.CUSTOMER, IdentityStatus.ACTIVE, false, 1, 1, false)));
        assertThat(service.isCurrent(new AuthenticatedCustomer(ID, PUBLIC_ID, 1, 0, NOW))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 28800, 28801})
    void absoluteExpiryAndFutureIssueTimeAreRejected(long ageSeconds) {
        assertThat(service.isCurrent(new AuthenticatedCustomer(ID, PUBLIC_ID, 1, 0, NOW.minusSeconds(ageSeconds)))).isFalse();
        verifyNoInteractions(identities);
    }

    @Test
    void deletedIdentityIsRejected() {
        assertThat(service.isCurrent(new AuthenticatedCustomer(ID, PUBLIC_ID, 1, 0, NOW))).isFalse();
    }

    @Test
    void commandAndSnapshotDoNotExposeCredentialsInTheirStringRepresentation() {
        assertThat(command().toString()).doesNotContain("local-only");
        assertThat(customer().toString()).doesNotContain("encoded-local-only");
    }

    private SessionIdentity known(SessionIdentity identity, boolean matches) {
        when(identities.findByUsername("synthetic.customer")).thenReturn(Optional.of(identity));
        when(passwords.matches("local-only", "encoded-local-only")).thenReturn(matches);
        return identity;
    }

    private void reject(Reason reason) {
        assertThatThrownBy(() -> service.authenticate(command(), CORRELATION))
                .isInstanceOfSatisfying(SessionLoginRejectedException.class,
                        failure -> assertThat(failure.reason()).isEqualTo(reason));
    }

    private LoginIdentityUserCommand command() {
        return new LoginIdentityUserCommand("synthetic.customer", "local-only");
    }
}
