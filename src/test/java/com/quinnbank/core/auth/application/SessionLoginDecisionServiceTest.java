package com.quinnbank.core.auth.application;

import com.quinnbank.core.auth.application.SessionLoginRejectedException.Reason;
import com.quinnbank.core.auth.application.port.out.AuthenticationAuditPort;
import com.quinnbank.core.auth.application.port.out.AuthenticationAuditPort.Action;
import com.quinnbank.core.auth.application.port.out.IdentityLoginStateWritePort;
import com.quinnbank.core.auth.application.port.out.SessionIdentityReadPort;
import com.quinnbank.core.auth.application.service.SessionLoginDecisionService;
import com.quinnbank.core.auth.domain.enums.IdentityOwnerType;
import com.quinnbank.core.auth.domain.enums.IdentityStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static com.quinnbank.core.auth.application.SessionTestFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SessionLoginDecisionServiceTest {
    private final SessionIdentityReadPort identities = mock(SessionIdentityReadPort.class);
    private final IdentityLoginStateWritePort states = mock(IdentityLoginStateWritePort.class);
    private final AuthenticationAuditPort audit = mock(AuthenticationAuditPort.class);
    private final SessionLoginDecisionService service = new SessionLoginDecisionService(identities, states, audit,
            Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofMinutes(15), Duration.ofMinutes(15));

    @Test
    void successUsesLockedCurrentStateAndRecordsEvidence() {
        var verified = customer();
        var current = customer();
        when(identities.findForUpdate(ID)).thenReturn(Optional.of(current));
        var result = service.accept(verified, CORRELATION);
        assertThat(result.publicUserId()).isEqualTo(PUBLIC_ID);
        assertThat(current.loginState().getLastAuthenticatedAt()).isEqualTo(NOW);
        verify(states).save(current.loginState());
        verify(audit).append(PUBLIC_ID, Action.PASSWORD_AUTHENTICATED, CORRELATION);
    }

    @Test
    void credentialChangedDuringPasswordCheckPreventsSuccess() {
        when(identities.findForUpdate(ID)).thenReturn(Optional.of(
                identity(IdentityOwnerType.CUSTOMER, IdentityStatus.ACTIVE, false, 1, 1, false)));
        assertThatThrownBy(() -> service.accept(customer(), CORRELATION)).isInstanceOf(SessionLoginRejectedException.class);
        verifyNoInteractions(states);
        verify(audit).append(PUBLIC_ID, Action.INVALID_CREDENTIALS, CORRELATION);
    }

    @Test
    void lockAcquiredDuringPasswordCheckCannotBeResetByStaleSuccess() {
        when(identities.findForUpdate(ID)).thenReturn(Optional.of(
                identity(IdentityOwnerType.CUSTOMER, IdentityStatus.ACTIVE, false, 1, 0, true)));
        assertThatThrownBy(() -> service.accept(customer(), CORRELATION)).isInstanceOf(SessionLoginRejectedException.class);
        verifyNoInteractions(states);
    }

    @Test
    void sixFailedPasswordsLockTheLatestStateAndAuditEveryDecision() {
        var current = customer();
        when(identities.findForUpdate(ID)).thenReturn(Optional.of(current));
        for (int attempt = 0; attempt < 6; attempt++) {
            service.reject(customer(), Reason.INVALID_CREDENTIALS, true, CORRELATION);
        }
        assertThat(current.loginState().isLockedAt(NOW)).isTrue();
        assertThat(current.loginState().getFailedAttempts()).isEqualTo(6);
        verify(audit, times(6)).append(PUBLIC_ID, Action.INVALID_CREDENTIALS, CORRELATION);
    }

    @Test
    void requiredNextStepDoesNotCountACorrectPasswordAsFailure() {
        service.reject(customer(), Reason.PASSWORD_CHANGE_REQUIRED, false, CORRELATION);
        verifyNoInteractions(states, identities);
        verify(audit).append(PUBLIC_ID, Action.PASSWORD_CHANGE_REQUIRED, CORRELATION);
    }

    @Test
    void unknownUserAuditDoesNotStoreTheSubmittedUsername() {
        service.reject(null, Reason.INVALID_CREDENTIALS, true, CORRELATION);
        verify(audit).append(null, Action.INVALID_CREDENTIALS, CORRELATION);
        verifyNoInteractions(states, identities);
    }
}
