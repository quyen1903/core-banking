package com.quinnbank.core.auth.adapter.out.persistence.identity_credential;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import com.quinnbank.core.auth.adapter.out.persistence.identity_user.IdentityUserJpaEntity;
import com.quinnbank.core.auth.adapter.out.persistence.identity_user.IdentityUserJpaRepository;
import com.quinnbank.core.auth.application.port.out.IdentityCredentialWritePort;
import com.quinnbank.core.auth.domain.model.IdentityCredential;

@Repository 
public class IdentityCredentialWritePersistenceAdapter implements IdentityCredentialWritePort {
    private final IdentityCredentialJpaRepository repository;
    private final IdentityUserJpaRepository userRepository;

    public IdentityCredentialWritePersistenceAdapter(
        IdentityCredentialJpaRepository repository,
        IdentityUserJpaRepository userRepository
    ) {
        this.repository = repository;
        this.userRepository = userRepository;
    }

    @Override
    public IdentityCredential save(IdentityCredential identityCredential) {
        IdentityCredentialJpaEntity entity;
        if (identityCredential.getVersion() == null) {
            IdentityUserJpaEntity userRef = userRepository.getReferenceById(identityCredential.getUserId());
            entity = IdentityCredentialPersistenceMapper.toNewEntity(identityCredential, userRef);
        } else {
            entity = repository.findByUserId(identityCredential.getUserId())
                .orElseThrow(() -> new RuntimeException("Identity credential not found for userId: " + identityCredential.getUserId()));
            if (!identityCredential.getVersion().equals(entity.version)) {
                throw new RuntimeException("Version conflict for identity credential with userId: " + identityCredential.getUserId());
            }
            IdentityCredentialPersistenceMapper.copyState(identityCredential, entity);
        }

        try{
            return IdentityCredentialPersistenceMapper.toDomain(repository.saveAndFlush(entity));
        }catch(Exception exception){
            throw new RuntimeException("Error occurred while saving identity credential", exception);
        }
    }

    @Override
    public Optional<IdentityCredential> findByUserId(UUID userId) {
        return repository.findByUserId(userId).map(IdentityCredentialPersistenceMapper::toDomain);
    }
}
