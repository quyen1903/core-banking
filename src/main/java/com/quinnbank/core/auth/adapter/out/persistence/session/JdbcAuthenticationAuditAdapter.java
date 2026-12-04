package com.quinnbank.core.auth.adapter.out.persistence.session;

import com.quinnbank.core.auth.application.port.out.AuthenticationAuditPort;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Insert-only application capability; database grants must separately restrict the runtime role. */
public class JdbcAuthenticationAuditAdapter implements AuthenticationAuditPort {
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public JdbcAuthenticationAuditAdapter(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(UUID publicUserId, Action action, UUID correlationId) {
        jdbc.update("""
                INSERT INTO quinnbank_session.authentication_audit_event
                    (event_id, occurred_at, public_user_id, action, correlation_id)
                VALUES (?, ?, ?, ?, ?)
                """, UUID.randomUUID(), Timestamp.from(clock.instant()), publicUserId, action.name(), correlationId);
    }
}
