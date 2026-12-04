package com.quinnbank.core.auth.adapter.out.persistence;

import com.quinnbank.core.auth.adapter.in.security.CustomerSessionPrincipal;
import com.quinnbank.core.auth.adapter.out.configuration.CustomerSessionUseCaseConfiguration;
import com.quinnbank.core.auth.adapter.out.configuration.LoginLockoutProperties;
import com.quinnbank.core.auth.adapter.out.configuration.SpringPasswordHashingAdapter;
import com.quinnbank.core.auth.adapter.out.persistence.identity_credential.*;
import com.quinnbank.core.auth.adapter.out.persistence.identity_login_state.*;
import com.quinnbank.core.auth.adapter.out.persistence.identity_user.*;
import com.quinnbank.core.auth.adapter.out.persistence.session.SessionIdentityPersistenceAdapter;
import com.quinnbank.core.auth.application.SessionLoginRejectedException;
import com.quinnbank.core.auth.application.command.LoginIdentityUserCommand;
import com.quinnbank.core.auth.application.port.in.CustomerSessionUseCase;
import com.quinnbank.core.auth.application.port.out.*;
import com.quinnbank.core.auth.application.result.AuthenticatedCustomer;
import com.quinnbank.core.auth.domain.enums.IdentityOwnerType;
import com.quinnbank.core.auth.domain.enums.IdentityStatus;
import com.quinnbank.core.auth.domain.model.IdentityCredential;
import com.quinnbank.core.auth.domain.model.IdentityLoginState;
import com.quinnbank.core.auth.domain.model.IdentityUser;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.*;

/** Opt-in, local-only PostgreSQL tests. Never reads .env or the application's datasource. */
@EnabledIfEnvironmentVariable(named = "SESSION_TEST_DB_PORT", matches = "[0-9]+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SessionPersistenceIntegrationTest {
    private AnnotationConfigApplicationContext context;
    private DriverManagerDataSource source;
    private JdbcTemplate jdbc;
    private final String schema = "session_test_" + UUID.randomUUID().toString().replace("-", "");
    private boolean ownsIdentitySchema;
    private boolean ownsSessionSchema;
    private CustomerSessionUseCase sessions;
    private TransactionTemplate transactions;
    private UUID identityId;
    private UUID publicId;
    private String username;

    @BeforeAll
    void start() throws Exception {
        int port = Integer.parseInt(System.getenv("SESSION_TEST_DB_PORT"));
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid local test port");
        source = new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:" + port
                + "/session_http_test?connectTimeout=10&socketTimeout=30", "session_test", "local-only");
        jdbc = new JdbcTemplate(source);
        if (Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from pg_namespace where nspname = 'quinnbank_session')", Boolean.class))) {
            throw new IllegalStateException("Use a disposable session_http_test database without quinnbank_session.");
        }
        String fixture = new ClassPathResource("auth-transaction-schema.sql")
                .getContentAsString(StandardCharsets.UTF_8).replace("${schema}", schema);
        try (var connection = source.getConnection()) {
            connection.setAutoCommit(false);
            ScriptUtils.executeSqlScript(connection, new ByteArrayResource(fixture.getBytes(StandardCharsets.UTF_8)));
            connection.commit();
            ownsIdentitySchema = true;
        }
        ownsSessionSchema = true; // Checked absent above; this run owns any schema created by its migration.
        Flyway.configure().dataSource(source).locations("classpath:db/session")
                .schemas("quinnbank_session").defaultSchema("quinnbank_session")
                .baselineOnMigrate(false).cleanDisabled(true).load().migrate();

        context = new AnnotationConfigApplicationContext();
        context.getEnvironment().setActiveProfiles("session-auth");
        context.getBeanFactory().registerSingleton("testDatabase", this);
        context.register(PersistenceConfiguration.class);
        context.refresh();
        sessions = context.getBean(CustomerSessionUseCase.class);
        transactions = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
    }

    @BeforeEach
    void seedSyntheticActiveIdentity() {
        identityId = UUID.randomUUID();
        publicId = UUID.randomUUID();
        username = "synthetic." + UUID.randomUUID();
        var now = Instant.now();
        String hash = context.getBean(PasswordHashingPort.class).encode("local-only");
        transactions.executeWithoutResult(status -> {
            context.getBean(IdentityUserWritePort.class).save(IdentityUser.restore(identityId, publicId, username,
                    IdentityOwnerType.CUSTOMER, UUID.randomUUID(), IdentityStatus.ACTIVE, 1, now, now, null));
            context.getBean(IdentityCredentialWritePort.class).save(IdentityCredential.create(identityId, publicId, hash, false));
            context.getBean(IdentityLoginStateWritePort.class).save(IdentityLoginState.create(identityId));
        });
    }

    @AfterAll
    void close() {
        if (context != null) context.close();
        if (jdbc == null) return;
        if (ownsSessionSchema) {
            // Exact, run-owned tables only. No CASCADE and no Flyway clean.
            jdbc.execute("drop table if exists quinnbank_session.spring_session_attributes");
            jdbc.execute("drop table if exists quinnbank_session.spring_session");
            jdbc.execute("drop table if exists quinnbank_session.authentication_audit_event");
            jdbc.execute("drop table if exists quinnbank_session.flyway_schema_history");
            jdbc.execute("drop schema if exists quinnbank_session");
        }
        if (ownsIdentitySchema) {
            jdbc.execute("drop table " + schema + ".identity_login_state");
            jdbc.execute("drop table " + schema + ".identity_credential");
            jdbc.execute("drop table " + schema + ".identity_user");
            jdbc.execute("drop schema " + schema);
        }
    }

    @Test
    void successfulPasswordDecisionCommitsStateAndAuditOutsideAnyTestTransaction() {
        var result = sessions.authenticate(command("local-only"), UUID.randomUUID());
        assertThat(result.publicUserId()).isEqualTo(publicId);
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        assertThat(jdbc.queryForObject("select last_authenticated_at is not null from " + schema
                + ".identity_login_state where user_id = ?", Boolean.class, identityId)).isTrue();
        assertThat(auditCount("PASSWORD_AUTHENTICATED")).isEqualTo(1);
    }

    @Test
    void concurrentRejectedPasswordsCommitEveryFailureAndLockIdentity() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            List<Future<?>> attempts = new ArrayList<>();
            for (int attempt = 0; attempt < 6; attempt++) {
                attempts.add(executor.submit(() -> assertThatThrownBy(() ->
                        sessions.authenticate(command("local-only-wrong"), UUID.randomUUID()))
                        .isInstanceOf(SessionLoginRejectedException.class)));
            }
            for (var attempt : attempts) attempt.get(30, TimeUnit.SECONDS);
        }
        assertThat(failedAttempts()).isEqualTo(6);
        assertThat(auditCount("INVALID_CREDENTIALS")).isEqualTo(6);
        assertThatThrownBy(() -> sessions.authenticate(command("local-only"), UUID.randomUUID()))
                .isInstanceOf(SessionLoginRejectedException.class);
        assertThat(auditCount("PASSWORD_AUTHENTICATED")).isZero();
    }

    @Test
    void successAuditFailureRollsBackLoginStateReset() {
        assertThatThrownBy(() -> sessions.authenticate(command("local-only-wrong"), UUID.randomUUID()))
                .isInstanceOf(SessionLoginRejectedException.class);
        var failure = context.getBean(AuditFailureSwitch.class);
        failure.rejectSuccess = true;
        try {
            assertThatThrownBy(() -> sessions.authenticate(command("local-only"), UUID.randomUUID()))
                    .isInstanceOf(DataAccessResourceFailureException.class);
        } finally {
            failure.rejectSuccess = false;
        }
        assertThat(failedAttempts()).isEqualTo(1);
        assertThat(auditCount("PASSWORD_AUTHENTICATED")).isZero();
    }

    @Test
    void callerTransactionDoesNotSurroundPasswordHashingOrUndoCommittedDenial() {
        transactions.executeWithoutResult(status -> {
            assertThatThrownBy(() -> sessions.authenticate(command("local-only-wrong"), UUID.randomUUID()))
                    .isInstanceOf(SessionLoginRejectedException.class);
            status.setRollbackOnly();
        });
        assertThat(failedAttempts()).isEqualTo(1);
        assertThat(auditCount("INVALID_CREDENTIALS")).isEqualTo(1);
    }

    @Test
    void migratedJdbcStorePersistsContextRotatesIdentifiersAndRevokesSessions() {
        var customer = sessions.authenticate(command("local-only"), UUID.randomUUID());
        var repository = new JdbcIndexedSessionRepository(jdbc,
                new TransactionTemplate(new DataSourceTransactionManager(source)));
        repository.setTableName("quinnbank_session.SPRING_SESSION");
        repository.setDefaultMaxInactiveInterval(Duration.ofMinutes(15));
        assertPersistenceLifecycle(repository, customer);
    }

    private <S extends Session> void assertPersistenceLifecycle(SessionRepository<S> repository, AuthenticatedCustomer customer) {
        var session = repository.createSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(
                        CustomerSessionPrincipal.from(customer), null, List.of())));
        repository.save(session);
        String originalId = session.getId();
        var restored = repository.findById(originalId);
        assertThat(restored != null).isTrue();
        SecurityContextImpl security = restored.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(security.getAuthentication().getCredentials()).isNull();
        assertThat(((CustomerSessionPrincipal) security.getAuthentication().getPrincipal()).publicUserId()).isEqualTo(publicId);
        restored.changeSessionId();
        repository.save(restored);
        assertThat(repository.findById(originalId) == null).isTrue();
        repository.deleteById(restored.getId());
        assertThat(repository.findById(restored.getId()) == null).isTrue();
    }

    @Test
    void jdbcStoreDoesNotRestoreIdleExpiredSession() {
        var repository = new JdbcIndexedSessionRepository(jdbc,
                new TransactionTemplate(new DataSourceTransactionManager(source)));
        repository.setTableName("quinnbank_session.SPRING_SESSION");
        assertIdleExpiry(repository);
    }

    private <S extends Session> void assertIdleExpiry(SessionRepository<S> repository) {
        var session = repository.createSession();
        session.setMaxInactiveInterval(Duration.ofMinutes(15));
        session.setLastAccessedTime(Instant.now().minus(Duration.ofMinutes(16)));
        repository.save(session);
        assertThat(repository.findById(session.getId()) == null).isTrue();
    }

    private LoginIdentityUserCommand command(String password) { return new LoginIdentityUserCommand(username, password); }
    private int failedAttempts() {
        return jdbc.queryForObject("select failed_attempts from " + schema + ".identity_login_state where user_id = ?",
                Integer.class, identityId);
    }
    private int auditCount(String action) {
        return jdbc.queryForObject("select count(*) from quinnbank_session.authentication_audit_event where public_user_id = ? and action = ?",
                Integer.class, publicId, action);
    }

    static final class AuditFailureSwitch implements AuthenticationAuditPort {
        private final AuthenticationAuditPort delegate;
        boolean rejectSuccess;
        AuditFailureSwitch(AuthenticationAuditPort delegate) { this.delegate = delegate; }
        @Override public void append(UUID publicUserId, Action action, UUID correlationId) {
            if (rejectSuccess && action == Action.PASSWORD_AUTHENTICATED) {
                throw new DataAccessResourceFailureException("Synthetic audit outage");
            }
            delegate.append(publicUserId, action, correlationId);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = {
            IdentityUserJpaRepository.class, IdentityCredentialJpaRepository.class, IdentityLoginStateJpaRepository.class})
    @Import({CustomerSessionUseCaseConfiguration.class, SessionIdentityPersistenceAdapter.class,
            IdentityUserWritePersistenceAdapter.class, IdentityCredentialWritePersistenceAdapter.class,
            IdentityLoginStateWritePersistenceAdapter.class})
    static class PersistenceConfiguration {
        @Bean DataSource dataSource(SessionPersistenceIntegrationTest database) { return database.source; }
        @Bean JdbcTemplate jdbcTemplate(DataSource source) { return new JdbcTemplate(source); }
        @Bean Clock clock() { return Clock.systemUTC(); }
        @Bean LoginLockoutProperties lockout() { return new LoginLockoutProperties(Duration.ofMinutes(15), Duration.ofMinutes(15)); }
        @Bean @Primary AuditFailureSwitch auditFailureSwitch(@Qualifier("authenticationAudit") AuthenticationAuditPort audit) {
            return new AuditFailureSwitch(audit);
        }
        @Bean PasswordHashingPort passwords() {
            var delegate = new SpringPasswordHashingAdapter();
            return new PasswordHashingPort() {
                @Override public String encode(String password) { return delegate.encode(password); }
                @Override public boolean matches(String raw, String encoded) {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                    return delegate.matches(raw, encoded);
                }
            };
        }
        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource source, SessionPersistenceIntegrationTest database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(source);
            factory.setPackagesToScan(IdentityUserJpaEntity.class.getPackageName(), IdentityCredentialJpaEntity.class.getPackageName(),
                    IdentityLoginStateJpaEntity.class.getPackageName());
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate", "hibernate.default_schema", database.schema,
                    "hibernate.jdbc.time_zone", "UTC"));
            return factory;
        }
        @Bean JpaTransactionManager transactionManager(EntityManagerFactory factory) { return new JpaTransactionManager(factory); }
    }
}
