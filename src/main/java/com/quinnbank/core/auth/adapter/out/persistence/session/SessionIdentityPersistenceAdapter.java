package com.quinnbank.core.auth.adapter.out.persistence.session;

import com.quinnbank.core.auth.adapter.out.persistence.identity_credential.IdentityCredentialJpaRepository;
import com.quinnbank.core.auth.adapter.out.persistence.identity_credential.IdentityCredentialPersistenceMapper;
import com.quinnbank.core.auth.adapter.out.persistence.identity_login_state.IdentityLoginStateJpaRepository;
import com.quinnbank.core.auth.adapter.out.persistence.identity_login_state.IdentityLoginStatePersistenceMapper;
import com.quinnbank.core.auth.adapter.out.persistence.identity_user.IdentityUserJpaEntity;
import com.quinnbank.core.auth.adapter.out.persistence.identity_user.IdentityUserJpaRepository;
import com.quinnbank.core.auth.adapter.out.persistence.identity_user.IdentityUserPersistenceMapper;
import com.quinnbank.core.auth.application.port.out.SessionIdentityReadPort;
import com.quinnbank.core.auth.application.result.SessionIdentity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Profile("session-auth")
@Transactional(readOnly = true)
public class SessionIdentityPersistenceAdapter implements SessionIdentityReadPort {
    private final IdentityUserJpaRepository users;
    private final IdentityCredentialJpaRepository credentials;
    private final IdentityLoginStateJpaRepository states;

    public SessionIdentityPersistenceAdapter(IdentityUserJpaRepository users,
            IdentityCredentialJpaRepository credentials, IdentityLoginStateJpaRepository states) {
        this.users = users;
        this.credentials = credentials;
        this.states = states;
    }

    @Override
    public Optional<SessionIdentity> findByUsername(String normalizedUsername) {
        return users.findByUsernameNormalized(normalizedUsername).flatMap(this::snapshot);
    }

    @Override
    public Optional<SessionIdentity> findById(UUID identityId) {
        return users.findById(identityId).flatMap(this::snapshot);
    }

    private Optional<SessionIdentity> snapshot(IdentityUserJpaEntity entity) {
        var user = IdentityUserPersistenceMapper.toDomain(entity);
        return credentials.findByUserId(user.getId()).flatMap(credential ->
                states.findByUserId(user.getId()).map(state -> new SessionIdentity(user,
                        IdentityCredentialPersistenceMapper.toDomain(credential),
                        IdentityLoginStatePersistenceMapper.toDomain(state))));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<SessionIdentity> findForUpdate(UUID identityId) {
        return users.findForUpdateById(identityId).flatMap(user ->
                credentials.findForUpdateByUserId(identityId).flatMap(credential ->
                        states.findForUpdateByUserId(identityId).map(state -> new SessionIdentity(
                                IdentityUserPersistenceMapper.toDomain(user),
                                IdentityCredentialPersistenceMapper.toDomain(credential),
                                IdentityLoginStatePersistenceMapper.toDomain(state)))));
    }
}
