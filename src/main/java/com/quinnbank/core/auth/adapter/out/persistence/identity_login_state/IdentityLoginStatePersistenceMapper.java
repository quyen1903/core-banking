package com.quinnbank.core.auth.adapter.out.persistence.identity_login_state;

import com.quinnbank.core.auth.adapter.out.persistence.identity_user.IdentityUserJpaEntity;
import com.quinnbank.core.auth.domain.model.IdentityLoginState;

public class IdentityLoginStatePersistenceMapper {

    private IdentityLoginStatePersistenceMapper() {}

    public static IdentityLoginStateJpaEntity toEntity(
        IdentityLoginState loginState,
        IdentityUserJpaEntity userRef
    ) {
        IdentityLoginStateJpaEntity entity = new IdentityLoginStateJpaEntity();
        entity.userId = loginState.getUserId();
        entity.user = userRef;
        entity.createdAt = loginState.getCreatedAt();
        entity.version = loginState.getVersion();
        copyState(loginState, entity);
        return entity;
    }

    public static IdentityLoginState toDomain(IdentityLoginStateJpaEntity entity) {
        return IdentityLoginState.restore(
            entity.userId,
            entity.failedAttempts,
            entity.failureWindowStartedAt,
            entity.lastFailedAt,
            entity.lockedUntil,
            entity.lastAuthenticatedAt,
            entity.createdAt,
            entity.updatedAt,
            entity.version
        );
    }

    static void copyState(
        IdentityLoginState state,
        IdentityLoginStateJpaEntity entity
    ) {
        entity.failedAttempts = state.getFailedAttempts();
        entity.failureWindowStartedAt = state.getFailureWindowStartedAt();
        entity.lastFailedAt = state.getLastFailedAt();
        entity.lockedUntil = state.getLockedUntil();
        entity.lastAuthenticatedAt = state.getLastAuthenticatedAt();
        entity.updatedAt = state.getUpdatedAt();
    }
}
