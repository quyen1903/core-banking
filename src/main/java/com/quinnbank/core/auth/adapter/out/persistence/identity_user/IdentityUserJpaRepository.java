package com.quinnbank.core.auth.adapter.out.persistence.identity_user;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

/**
 * Define data access operations
 */
public interface IdentityUserJpaRepository  extends JpaRepository<IdentityUserJpaEntity, UUID> {
    boolean existsByUsernameNormalized(String usernameNormalized);
    Optional<IdentityUserJpaEntity> findByUsernameNormalized(String usernameNormalized);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<IdentityUserJpaEntity> findForUpdateById(UUID id);
}
