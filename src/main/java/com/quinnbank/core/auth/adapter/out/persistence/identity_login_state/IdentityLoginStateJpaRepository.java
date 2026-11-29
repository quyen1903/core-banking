package com.quinnbank.core.auth.adapter.out.persistence.identity_login_state;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;


import jakarta.persistence.LockModeType;

import java.util.UUID;
import java.util.Optional;

public interface IdentityLoginStateJpaRepository extends JpaRepository<IdentityLoginStateJpaEntity, UUID> {
    Optional<IdentityLoginStateJpaEntity> findByUserId(UUID id);
    
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<IdentityLoginStateJpaEntity> findForUpdateByUserId(UUID userId);
}
