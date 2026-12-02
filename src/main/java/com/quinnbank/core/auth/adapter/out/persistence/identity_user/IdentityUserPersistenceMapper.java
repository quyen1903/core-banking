package com.quinnbank.core.auth.adapter.out.persistence.identity_user;

import com.quinnbank.core.auth.domain.model.IdentityUser;

// Converts the domain IdentityUser into a new JPA entity for persistence.
public class IdentityUserPersistenceMapper {

    private IdentityUserPersistenceMapper() {}

    public static IdentityUserJpaEntity toEntity(IdentityUser identityUser) {
        IdentityUserJpaEntity entity = new IdentityUserJpaEntity();
        entity.id = identityUser.getId();
        entity.publicId = identityUser.getPublicId();
        entity.ownerId = identityUser.getOwnerId();
        entity.ownerType = identityUser.getOwnerType();
        entity.createdAt = identityUser.getCreateAt();
        entity.version = identityUser.getVersion();

        copyState(identityUser, entity);
        return entity;
    }

    public static IdentityUser toDomain(IdentityUserJpaEntity entity) {
        return IdentityUser.restore(
            entity.id,
            entity.publicId,
            entity.usernameNormalized,
            entity.ownerType,
            entity.ownerId,
            entity.status,
            entity.securityVersion,
            entity.createdAt,
            entity.updatedAt,
            entity.version
        );
    }

    public static void copyState(
        IdentityUser state, 
        IdentityUserJpaEntity entity
    ) {
        entity.username = state.getUsername();
        entity.usernameNormalized = IdentityUser.normalizeUsername(state.getUsername());
        entity.status = state.getStatus();
        entity.securityVersion = state.getSecurityVersion();
        entity.updatedAt = state.getUpdateAt();
    }
}
