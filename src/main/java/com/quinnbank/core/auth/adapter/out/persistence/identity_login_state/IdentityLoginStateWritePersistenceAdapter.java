package com.quinnbank.core.auth.adapter.out.persistence.identity_login_state;

import com.quinnbank.core.auth.adapter.out.configuration.LoginLockoutProperties;
import com.quinnbank.core.auth.adapter.out.persistence.identity_user.IdentityUserJpaEntity;
import com.quinnbank.core.auth.adapter.out.persistence.identity_user.IdentityUserJpaRepository;
import com.quinnbank.core.auth.application.IdentityLoginStateConflictException;
import com.quinnbank.core.auth.application.port.out.IdentityLoginStateWritePort;
import com.quinnbank.core.auth.domain.model.IdentityLoginState;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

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
    @Transactional
    public IdentityLoginState save(IdentityLoginState loginState) {
        IdentityLoginStateJpaEntity entity;
        if (loginState.getVersion() == null) {
            IdentityUserJpaEntity userRef = userRepository.getReferenceById(loginState.getUserId());
            entity = IdentityLoginStatePersistenceMapper.toEntity(loginState, userRef);
        } else {
            entity = repository.findByUserId(loginState.getUserId())
                .orElseThrow(IdentityLoginStateConflictException::new);
            if (!loginState.getVersion().equals(entity.version)) {
                throw new IdentityLoginStateConflictException();
            }
            IdentityLoginStatePersistenceMapper.copyState(loginState, entity);
        }

        try {
            return IdentityLoginStatePersistenceMapper.toDomain(repository.saveAndFlush(entity));
        } catch (OptimisticLockingFailureException exception) {
            // @Version also rejects a competing write after the version check above.
            throw new IdentityLoginStateConflictException(exception);
        }
    }

    @Override
    public Optional<IdentityLoginState> findByUserId(UUID userId) {
        return repository.findByUserId(userId).map(IdentityLoginStatePersistenceMapper::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailedAttempt(UUID userId) {
        IdentityLoginStateJpaEntity entity = repository
            .findForUpdateByUserId(userId)
            .orElseThrow(() -> new IllegalStateException("Missing identity login state"));

        IdentityLoginState state = IdentityLoginStatePersistenceMapper.toDomain(entity);
        state.recordFailedAttempt(clock.instant(), lockout.failureWindow(), lockout.lockDuration());
        // The REQUIRES_NEW transaction and row lock already cover this shared save path.
        save(state);
    }
}
