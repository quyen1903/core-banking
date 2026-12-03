package com.quinnbank.core.auth.adapter.out.session;

import java.util.UUID;
import com.quinnbank.core.auth.application.LoginRejectedException;
import com.quinnbank.core.auth.application.port.out.*;
import com.quinnbank.core.auth.application.result.LoginIdentityUserResult;
import com.quinnbank.core.auth.domain.enums.IdentityOwnerType;
import com.quinnbank.core.auth.domain.model.IdentityLoginState;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Profile("session-auth")
public class JdbcSessionIdentityAdapter implements LoginCompletionPort, SessionIdentityPort, AuthAuditPort {
    private static final String ELIGIBLE = """
        select u.public_id from identity_user u
        join identity_credential c on c.user_id = u.id
        join identity_login_state s on s.user_id = u.id
        where u.public_id = ? and u.security_version = ? and c.version = ?
          and u.status = 'ACTIVE' and u.owner_type = 'CUSTOMER' and not c.must_change_password
          and (s.locked_until is null or s.locked_until <= current_timestamp)
        """;
    private final JdbcTemplate jdbc;
    private final IdentityLoginStateWritePort states;

    public JdbcSessionIdentityAdapter(JdbcTemplate jdbc, IdentityLoginStateWritePort states) {
        this.jdbc = jdbc;
        this.states = states;
    }

    @Override
    @Transactional
    public void complete(IdentityLoginState state, LoginIdentityUserResult verified) {
        // Password hashing has finished. Lock only during the final check, counter reset and audit.
        if (jdbc.queryForList(ELIGIBLE + " for update of s for share of u, c", UUID.class,
                verified.publicUserId(), verified.securityVersion(), verified.credentialVersion()).isEmpty()) {
            throw new LoginRejectedException("Identity or credential changed during authentication");
        }
        states.save(state);
        record(Event.PASSWORD_AUTHENTICATED, verified.ownerType(), verified.publicUserId());
    }

    @Override
    public boolean isCurrent(UUID publicId, long securityVersion, long credentialVersion) {
        return !jdbc.queryForList(ELIGIBLE, UUID.class, publicId, securityVersion, credentialVersion).isEmpty();
    }

    @Override
    public void record(Event event, IdentityOwnerType owner, UUID publicId) {
        jdbc.update("""
            insert into audit_event(event_id, occurred_at, actor_type, actor_id, action, outcome, correlation_id, channel)
            values (?, current_timestamp, ?, ?, ?, ?, ?, 'WEB')
            """, UUID.randomUUID(), owner == null ? "ANONYMOUS" : owner.name(),
            publicId == null ? null : publicId.toString(), event.name(), event.outcome, UUID.randomUUID().toString());
    }
}
