package com.quinnbank.core.auth.adapter.out.persistence.identity_login_state;

import com.quinnbank.core.auth.adapter.out.configuration.LoginLockoutProperties;
import com.quinnbank.core.auth.adapter.out.persistence.identity_user.IdentityUserJpaEntity;
import com.quinnbank.core.auth.adapter.out.persistence.identity_user.IdentityUserJpaRepository;
import com.quinnbank.core.auth.application.port.out.IdentityLoginStateWritePort;
import com.quinnbank.core.auth.domain.model.IdentityLoginState;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;

@Repository
public class IdentityLoginStateWritePersistenceAdapter implements IdentityLoginStateWritePort {
    private final IdentityLoginStateJpaRepository repository;
    private final IdentityUserJpaRepository userRepository;
    private final Clock clock;
    private final LoginLockoutProperties lockout;

    public IdentityLoginStateWritePersistenceAdapter (
        IdentityLoginStateJpaRepository repository,
        IdentityUserJpaRepository userRepository,
        Clock clock,
        LoginLockoutProperties lockout
    ) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.clock = clock;
        this.lockout = lockout;
    }

    @Override
    public void save(IdentityLoginState loginState) {
        IdentityUserJpaEntity userRef = userRepository.getReferenceById(loginState.getUserId());
        IdentityLoginStateJpaEntity entity = IdentityLoginStatePersistenceMapper.toNewEntity(loginState, userRef);
        try {
            repository.saveAndFlush(entity);
        } catch (Exception exception) {
            throw new RuntimeException("Error occurred while saving identity login state", exception);
        }
    }


    @Override
    public Optional<IdentityLoginState> findByUserId(UUID userId) {
        return repository.findByUserId(userId).map(IdentityLoginStatePersistenceMapper::toNewDomain);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailedAttempt(UUID userId) {
        IdentityLoginStateJpaEntity entity = repository
            .findForUpdateByUserId(userId)
            .orElseThrow(() -> new IllegalStateException("Missing identity login state"));

        IdentityLoginState state = IdentityLoginStatePersistenceMapper.toNewDomain(entity);
        state.recordFailedAttempt(clock.instant(), lockout.failureWindow(), lockout.lockDuration());

        entity.failedAttempts = state.getFailedAttempts();
        entity.failureWindowStartedAt = state.getFailureWindowStartedAt();
        entity.lastFailedAt = state.getLastFailedAt();
        entity.lockedUntil = state.getLockedUntil();
        entity.updatedAt = state.getUpdatedAt();
    }

    @Override
    public void recordSuccessfulAttempt(
        UUID userId,
        IdentityLoginState identityLoginState
    ) {
        IdentityLoginStateJpaEntity entity = repository
            .findForUpdateByUserId(userId)
            .orElseThrow(() -> new IllegalStateException("Missing identity login state"));

        entity.failedAttempts = identityLoginState.getFailedAttempts();
        entity.failureWindowStartedAt = identityLoginState.getFailureWindowStartedAt();
        entity.lastFailedAt = identityLoginState.getLastFailedAt();
        entity.updatedAt = identityLoginState.getUpdatedAt();
    }

}
