package com.quinnbank.core.auth.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class IdentityLoginState {
    private final UUID userId;
    private int failedAttempts;
    private Instant failureWindowStartedAt;
    private Instant lastFailedAt;
    private Instant lockedUntil;
    private Instant lastAuthenticatedAt;
    private final Instant createdAt;
    private Instant updatedAt;
    private final Long version;

    public static IdentityLoginState restore(
        UUID userId,
        int failedAttempts,
        Instant failureWindowStartedAt,
        Instant lastFailedAt,
        Instant lockedUntil,
        Instant lastAuthenticatedAt,
        Instant createdAt,
        Instant updatedAt,
        long version
    ) {
        if (version < 0) {
            throw new IllegalArgumentException("Login state version must not be negative");
        }
        return new IdentityLoginState(
            userId,
            failedAttempts, 
            failureWindowStartedAt, 
            lastFailedAt,
            lockedUntil, 
            lastAuthenticatedAt, 
            createdAt, 
            updatedAt,
            version
        );
    }

    public static IdentityLoginState create(UUID userId) {
        Instant now = Instant.now();
        return new IdentityLoginState(
            userId,
            0,
            null,
            null,
            null,
            null,
            now,
            now,
            null
        );
    }

    /**
     * Determines whether the identity is currently locked.
     * 
     * @param now the current timestamp
     * @return true if a lock expiration time exists and has not
     *         been reached; false otherwise
     */
    public boolean isLockedAt(Instant now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    /**
     * Records a failed authentication attempt within a fixed failure window.
     *
     * Attempts made during an active lock are ignored and do not
     * extend the lock duration.
     *
     * The failure counter is reset when the previous lock expires
     * or the failure window expires or has not been initialized.
     *
     * The identity is locked after six failed attempts within
     * the same failure window.
     *
     * @param now the current timestamp
     * @param window the duration of the failure tracking window
     * @param lockDuration the duration of the identity lock
     */
    public void recordFailedAttempt(
        Instant now,
        Duration window,
        Duration lockDuration
    ) {
        // Ignore failed attempts while the identity is actively locked.
        if (isLockedAt(now)) {
            return;
        }

        // The window is considered expired if:
        // 1. No failure window has been initialized.
        // 2. The current time has reached or passed the window's end.
        // Short-circuit evaluation prevents a NullPointerException.
        boolean windowExpired = failureWindowStartedAt == null || !now.isBefore(failureWindowStartedAt.plus(window));

        // Start a new failure window if the previous lock has expired
        // or the current failure window is no longer valid.
        if (lockedUntil != null || windowExpired) {
            failedAttempts = 0;
            failureWindowStartedAt = now;
            lockedUntil = null;
        }

        // Record the current failed authentication attempt.
        failedAttempts++;
        lastFailedAt = now;
        updatedAt = now;

        // Lock the identity when the failure threshold is reached.
        if (failedAttempts >= 6) {
            lockedUntil = now.plus(lockDuration);
        }
    }

    public void recordSuccessfulLogin(Instant now) {
        if (isLockedAt(now)) {
            throw new IllegalStateException("Cannot record successful login while identity is locked");
        }
        this.failedAttempts = 0;
        this.failureWindowStartedAt = null;
        this.lockedUntil = null;
        this.lastAuthenticatedAt = now;
        this.updatedAt = now;
    }
}
