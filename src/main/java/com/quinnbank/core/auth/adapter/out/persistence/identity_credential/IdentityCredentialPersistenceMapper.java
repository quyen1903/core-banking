package com.quinnbank.core.auth.adapter.out.persistence.identity_credential;

import com.quinnbank.core.auth.adapter.out.persistence.identity_user.IdentityUserJpaEntity;
import com.quinnbank.core.auth.domain.model.IdentityCredential;
 
public class IdentityCredentialPersistenceMapper {
    
    private IdentityCredentialPersistenceMapper() {
        // Private constructor to prevent instantiation
    }

    public static IdentityCredentialJpaEntity toNewEntity(
        IdentityCredential identityCredential,
        IdentityUserJpaEntity userRef
    ) {
        IdentityCredentialJpaEntity entity = new IdentityCredentialJpaEntity();
        
        entity.userId = identityCredential.getUserId();
        entity.user = userRef;
        entity.createdAt = identityCredential.getCreatedAt();
        entity.version = identityCredential.getVersion();

        copyState(identityCredential, entity);
        return entity;
    }

    public static IdentityCredential toDomain(IdentityCredentialJpaEntity entity) {
        return IdentityCredential.restore(
            entity.userId,
            entity.user.getPublicId(),
            entity.passwordHash,
            entity.passwordChangedAt,
            entity.mustChangePassword,
            entity.createdAt,
            entity.updatedAt,
            entity.version
        );
    }

    static void copyState(
        IdentityCredential identityCredential,
        IdentityCredentialJpaEntity entity
    ) {
        entity.passwordHash = identityCredential.getPasswordHash();
        entity.passwordChangedAt = identityCredential.getPasswordChangedAt();
        entity.mustChangePassword = identityCredential.isMustChangePassword();
        entity.updatedAt = identityCredential.getUpdatedAt();
    }

}
