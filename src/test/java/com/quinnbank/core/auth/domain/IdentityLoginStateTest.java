package com.quinnbank.core.auth.domain;

import com.quinnbank.core.auth.domain.model.IdentityLoginState;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IdentityLoginStateTest {
    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");

    @Test
    void successAtLockExpiryUsesTheSuppliedTimeAndPreservesHistoryAndVersion() {
        var firstFailure = NOW.minusSeconds(1200);
        var lastFailure = NOW.minusSeconds(900);
        var createdAt = NOW.minusSeconds(3600);
        var state = IdentityLoginState.restore(UUID.randomUUID(), 6, firstFailure, lastFailure,
            NOW, null, createdAt, lastFailure, 6L);

        state.recordSuccessfulLogin(NOW);

        assertThat(state.getFailedAttempts()).isZero();
        assertThat(state.getFailureWindowStartedAt()).isNull();
        assertThat(state.getLockedUntil()).isNull();
        assertThat(state.getLastFailedAt()).isEqualTo(lastFailure);
        assertThat(state.getLastAuthenticatedAt()).isEqualTo(NOW);
        assertThat(state.getUpdatedAt()).isEqualTo(NOW);
        assertThat(state.getCreatedAt()).isEqualTo(createdAt);
        assertThat(state.getVersion()).isEqualTo(6L);
    }

    @Test
    void successDuringAnActiveLockLeavesTheStateUnchanged() {
        var state = IdentityLoginState.restore(UUID.randomUUID(), 6, NOW.minusSeconds(60), NOW,
            NOW.plusSeconds(900), null, NOW.minusSeconds(3600), NOW, 6L);

        assertThatThrownBy(() -> state.recordSuccessfulLogin(NOW))
            .isInstanceOf(IllegalStateException.class);
        assertThat(state.getFailedAttempts()).isEqualTo(6);
        assertThat(state.getLockedUntil()).isEqualTo(NOW.plusSeconds(900));
        assertThat(state.getLastAuthenticatedAt()).isNull();
        assertThat(state.getVersion()).isEqualTo(6L);
    }
}
