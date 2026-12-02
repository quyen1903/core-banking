package com.quinnbank.core.auth.adapter.out.persistence.identity_login_state;

import com.quinnbank.core.auth.adapter.out.configuration.LoginLockoutProperties;
import com.quinnbank.core.auth.adapter.out.persistence.identity_user.IdentityUserJpaEntity;
import com.quinnbank.core.auth.adapter.out.persistence.identity_user.IdentityUserJpaRepository;
import com.quinnbank.core.auth.application.IdentityLoginStateConflictException;
import com.quinnbank.core.auth.domain.model.IdentityLoginState;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class IdentityLoginStateWritePersistenceAdapterTest {
    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
    private final UUID userId = UUID.randomUUID();
    private final IdentityLoginStateJpaRepository repository = mock(IdentityLoginStateJpaRepository.class);
    private final IdentityUserJpaRepository users = mock(IdentityUserJpaRepository.class);
    private final IdentityUserJpaEntity userRef = mock(IdentityUserJpaEntity.class);
    private final IdentityLoginStateWritePersistenceAdapter adapter = new IdentityLoginStateWritePersistenceAdapter(
        repository, users, Clock.fixed(NOW, ZoneOffset.UTC),
        new LoginLockoutProperties(Duration.ofMinutes(15), Duration.ofMinutes(15)));

    @Test
    void newStateReturnsTheAssignedVersionWithoutMutatingTheInput() {
        var state = IdentityLoginState.create(userId);
        when(users.getReferenceById(userId)).thenReturn(userRef);
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> {
            IdentityLoginStateJpaEntity row = invocation.getArgument(0);
            assertThat(row.version).isNull();
            assertThat(row.userId).isEqualTo(userId);
            assertThat(row.user).isSameAs(userRef);
            row.version = 0L; // Simulate the persistence provider assigning the first version.
            return row;
        });

        var saved = adapter.save(state);

        assertThat(saved.getVersion()).isZero();
        assertThat(saved.getCreatedAt()).isEqualTo(state.getCreatedAt());
        assertThat(state.getVersion()).isNull();
    }

    @Test
    void updateUsesTheExistingRowAndPreservesItsIdentityAndCreationTime() {
        var state = state(7L);
        var row = IdentityLoginStatePersistenceMapper.toEntity(state, userRef);
        row.createdAt = NOW.minusSeconds(7200);
        state.recordSuccessfulLogin(NOW);
        when(repository.findByUserId(userId)).thenReturn(Optional.of(row));
        when(repository.saveAndFlush(row)).thenAnswer(invocation -> {
            assertThat(row.version).isEqualTo(7L);
            row.version = 8L;
            return row;
        });

        var saved = adapter.save(state);

        verify(repository).saveAndFlush(row);
        verifyNoInteractions(users);
        assertThat(row.user).isSameAs(userRef);
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getCreatedAt()).isEqualTo(NOW.minusSeconds(7200));
        assertThat(saved.getFailedAttempts()).isZero();
        assertThat(saved.getFailureWindowStartedAt()).isNull();
        assertThat(saved.getLockedUntil()).isNull();
        assertThat(saved.getLastFailedAt()).isEqualTo(NOW.minusSeconds(900));
        assertThat(saved.getLastAuthenticatedAt()).isEqualTo(NOW);
        assertThat(saved.getUpdatedAt()).isEqualTo(NOW);
        assertThat(saved.getVersion()).isEqualTo(8L);
        assertThat(state.getVersion()).isEqualTo(7L);
    }

    @Test
    void staleStateCannotOverwriteAnExistingRow() {
        var stale = state(7L);
        var row = IdentityLoginStatePersistenceMapper.toEntity(state(8L), userRef);
        when(repository.findByUserId(userId)).thenReturn(Optional.of(row));
        stale.recordSuccessfulLogin(NOW);

        assertThatThrownBy(() -> adapter.save(stale)).isInstanceOf(IdentityLoginStateConflictException.class);

        assertThat(row.failedAttempts).isEqualTo(6);
        assertThat(row.lockedUntil).isEqualTo(NOW);
        assertThat(row.lastAuthenticatedAt).isNull();
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void missingVersionedStateIsRejectedInsteadOfInserted() {
        assertThatThrownBy(() -> adapter.save(state(0L)))
            .isInstanceOf(IdentityLoginStateConflictException.class);
        verify(repository, never()).saveAndFlush(any());
        verifyNoInteractions(users);
    }

    @Test
    void aConflictAtFlushIsReportedToTheCaller() {
        var state = state(7L);
        var row = IdentityLoginStatePersistenceMapper.toEntity(state, userRef);
        var conflict = new OptimisticLockingFailureException("Synthetic concurrent update");
        when(repository.findByUserId(userId)).thenReturn(Optional.of(row));
        when(repository.saveAndFlush(row)).thenThrow(conflict);

        assertThatThrownBy(() -> adapter.save(state))
            .isInstanceOf(IdentityLoginStateConflictException.class).hasCause(conflict);
    }

    @Test
    void anInsertConstraintFailureIsNotHiddenOrRetriedAsAnUpdate() {
        var failure = new DataIntegrityViolationException("Synthetic insert constraint failure");
        when(users.getReferenceById(userId)).thenReturn(userRef);
        when(repository.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(() -> adapter.save(IdentityLoginState.create(userId))).isSameAs(failure);
        verify(repository, never()).findByUserId(any());
    }

    private IdentityLoginState state(long version) {
        return IdentityLoginState.restore(userId, 6, NOW.minusSeconds(1200), NOW.minusSeconds(900),
            NOW, null, NOW.minusSeconds(3600), NOW.minusSeconds(900), version);
    }
}
