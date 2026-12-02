package com.quinnbank.core.auth.adapter.out.persistence;

import com.quinnbank.core.auth.application.IdentityLoginStateConflictException;
import com.quinnbank.core.auth.application.port.in.CommandAuthUseCase;
import com.quinnbank.core.auth.application.port.out.IdentityCredentialWritePort;
import com.quinnbank.core.auth.application.port.out.IdentityLoginStateWritePort;
import com.quinnbank.core.auth.application.port.out.IdentityUserWritePort;
import com.quinnbank.core.auth.application.port.out.PasswordHashingPort;
import com.quinnbank.core.auth.domain.enums.IdentityOwnerType;
import com.quinnbank.core.auth.domain.enums.IdentityStatus;
import com.quinnbank.core.auth.domain.model.IdentityCredential;
import com.quinnbank.core.auth.domain.model.IdentityLoginState;
import com.quinnbank.core.auth.domain.model.IdentityUser;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/** Real PostgreSQL writes in an isolated synthetic schema; no test-managed transaction. */
@SpringJUnitConfig(AuthRegistrationTransactionTest.PersistenceTestConfiguration.class)
@EnabledIfEnvironmentVariable(named = "AUTH_TRANSACTION_TEST", matches = "true")
@TestPropertySource(properties = {"quinnbank.auth.login.failure-window=15m", "quinnbank.auth.login.lock-duration=15m"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
class IdentityLoginStatePersistenceIntegrationTest {
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private final IdentityLoginStateWritePort states;
    private final IdentityUserWritePort users;
    private final IdentityCredentialWritePort credentials;
    private final CommandAuthUseCase auth;
    private final PasswordHashingPort hashing;
    private final JdbcTemplate jdbc;
    private final AuthTransactionTestDatabase database;
    private final PlatformTransactionManager transactionManager;

    @Autowired
    IdentityLoginStatePersistenceIntegrationTest(
        IdentityLoginStateWritePort states, IdentityUserWritePort users,
        IdentityCredentialWritePort credentials, CommandAuthUseCase auth, PasswordHashingPort hashing,
        JdbcTemplate jdbc, AuthTransactionTestDatabase database, PlatformTransactionManager transactionManager
    ) {
        this.states = states;
        this.users = users;
        this.credentials = credentials;
        this.auth = auth;
        this.hashing = hashing;
        this.jdbc = jdbc;
        this.database = database;
        this.transactionManager = transactionManager;
    }

    @BeforeEach
    void prepareIsolatedSchema() {
        jdbc.update("delete from " + database.table("identity_login_state"));
        jdbc.update("delete from " + database.table("identity_credential"));
        jdbc.update("delete from " + database.table("identity_user"));
        reset(hashing);
    }

    @AfterAll
    static void removeTestSchema(@Autowired AuthTransactionTestDatabase database) throws SQLException {
        database.close();
    }

    @Test
    void saveInsertsThenUpdatesTheSameRowAndReturnsVersionsForFurtherWrites() {
        var user = createUser();
        var saved = states.save(IdentityLoginState.create(user.getId()));
        assertThat(saved.getVersion()).isZero();
        var original = readState(user);
        var createdAt = original.getCreatedAt();

        original.recordFailedAttempt(Instant.now(), WINDOW, WINDOW);
        var failed = states.save(original);
        assertThat(failed.getVersion()).isEqualTo(1L);
        assertThat(readState(user).getFailedAttempts()).isEqualTo(1);

        failed.recordSuccessfulLogin(Instant.now());
        var successful = states.save(failed);
        var stored = readState(user);

        assertThat(successful.getVersion()).isEqualTo(2L);
        assertThat(stored.getVersion()).isEqualTo(2L);
        assertThat(stored.getCreatedAt()).isEqualTo(createdAt);
        assertThat(stored.getFailedAttempts()).isZero();
        assertThat(stored.getFailureWindowStartedAt()).isNull();
        assertThat(stored.getLockedUntil()).isNull();
        assertThat(stored.getLastFailedAt()).isNotNull();
        assertThat(stored.getLastAuthenticatedAt()).isNotNull().isEqualTo(stored.getUpdatedAt());
        assertOneStateRow();
    }

    @Test
    void expiredLockIsClearedAndAuthenticationTimeIsPersisted() {
        var user = createUser();
        var state = states.save(IdentityLoginState.create(user.getId()));
        var failureTime = Instant.now().minusSeconds(1800);
        for (int i = 0; i < 6; i++) {
            state.recordFailedAttempt(failureTime.plusSeconds(i), WINDOW, WINDOW);
        }
        var locked = states.save(state);
        assertThat(readState(user).getLockedUntil()).isNotNull();

        locked.recordSuccessfulLogin(Instant.now());
        states.save(locked);

        var stored = readState(user);
        assertThat(stored.getLockedUntil()).isNull();
        assertThat(stored.getFailedAttempts()).isZero();
        assertThat(stored.getLastAuthenticatedAt()).isNotNull();
    }

    @Test
    void staleSuccessfulStateCannotEraseAConcurrentLockout() {
        var user = createUser();
        states.save(IdentityLoginState.create(user.getId()));
        var stale = readState(user);
        for (int i = 0; i < 6; i++) {
            states.recordFailedAttempt(user.getId());
        }
        stale.recordSuccessfulLogin(Instant.now());

        assertThatThrownBy(() -> states.save(stale)).isInstanceOf(IdentityLoginStateConflictException.class);

        var stored = readState(user);
        assertThat(stored.getFailedAttempts()).isEqualTo(6);
        assertThat(stored.isLockedAt(Instant.now())).isTrue();
        assertThat(stored.getLastAuthenticatedAt()).isNull();
        assertOneStateRow();
    }

    @Test
    void insertingANewStateForAnExistingUserDoesNotResetTheStoredState() {
        var user = createUser();
        states.save(IdentityLoginState.create(user.getId()));
        states.recordFailedAttempt(user.getId());
        var original = readState(user);

        assertThatThrownBy(() -> states.save(IdentityLoginState.create(user.getId())))
            .isInstanceOf(DataIntegrityViolationException.class);

        var stored = readState(user);
        assertThat(stored.getFailedAttempts()).isEqualTo(1);
        assertThat(stored.getVersion()).isEqualTo(original.getVersion());
        assertThat(stored.getCreatedAt()).isEqualTo(original.getCreatedAt());
        assertOneStateRow();
    }

    @Test
    void missingVersionedStateIsNotRecreated() {
        var user = createUser();
        var now = Instant.now();
        var missing = IdentityLoginState.restore(user.getId(), 0, null, null, null, null, now, now, 0L);

        assertThatThrownBy(() -> states.save(missing)).isInstanceOf(IdentityLoginStateConflictException.class);
        assertThat(states.findByUserId(user.getId())).isEmpty();
    }

    @Test
    void simultaneousVersionedWritesAllowOnlyOneWinner() throws Exception {
        var user = createUser();
        states.save(IdentityLoginState.create(user.getId()));
        var ready = new CountDownLatch(2);
        var write = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var results = new ArrayList<Future<Boolean>>();
            for (int i = 0; i < 2; i++) {
                results.add(executor.submit(() -> {
                    try {
                        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                            var state = readState(user);
                            ready.countDown();
                            awaitWrite(write);
                            state.recordFailedAttempt(Instant.now(), WINDOW, WINDOW);
                            states.save(state);
                        });
                        return true;
                    } catch (IdentityLoginStateConflictException expected) {
                        return false;
                    }
                }));
            }
            try {
                assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            } finally {
                write.countDown();
            }
            int successes = 0;
            for (var result : results) {
                if (result.get(20, TimeUnit.SECONDS)) {
                    successes++;
                }
            }
            assertThat(successes).isEqualTo(1);
        }
        assertThat(readState(user).getFailedAttempts()).isEqualTo(1);
        assertThat(readState(user).getVersion()).isEqualTo(1L);
    }

    @Test
    void simultaneousFailedAttemptsAreAllCountedAndLockTheIdentity() throws Exception {
        var user = createUser();
        states.save(IdentityLoginState.create(user.getId()));
        try (var executor = Executors.newFixedThreadPool(6)) {
            var results = new ArrayList<Future<?>>();
            for (int i = 0; i < 6; i++) {
                results.add(executor.submit(() -> states.recordFailedAttempt(user.getId())));
            }
            for (var result : results) {
                result.get(20, TimeUnit.SECONDS);
            }
        }
        var stored = readState(user);
        assertThat(stored.getFailedAttempts()).isEqualTo(6);
        assertThat(stored.isLockedAt(Instant.now())).isTrue();
        assertThat(stored.getVersion()).isEqualTo(6L);
    }

    @Test
    void loginUpdatesTheExistingStateAfterPasswordVerification() {
        var user = createUser();
        states.save(IdentityLoginState.create(user.getId()));
        states.recordFailedAttempt(user.getId());
        when(hashing.matches("local-only-password", "local-only-hash")).thenReturn(true);

        var result = auth.login(user.getUsername(), "local-only-password");

        assertThat(result.publicUserId()).isEqualTo(user.getPublicId());
        assertThat(readState(user).getFailedAttempts()).isZero();
        assertThat(readState(user).getLastAuthenticatedAt()).isNotNull();
        assertOneStateRow();
    }

    @Test
    void failedAttemptRemainsCommittedAfterLoginRejectsThePassword() {
        var user = createUser();
        states.save(IdentityLoginState.create(user.getId()));

        assertThatThrownBy(() -> auth.login(user.getUsername(), "local-only-wrong"))
            .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid username or password");

        assertThat(readState(user).getFailedAttempts()).isEqualTo(1);
        assertThat(readState(user).getLastAuthenticatedAt()).isNull();
    }

    private IdentityUser createUser() {
        var now = Instant.now();
        var user = IdentityUser.restore(UUID.randomUUID(), UUID.randomUUID(), "synthetic." + UUID.randomUUID(),
            IdentityOwnerType.CUSTOMER, UUID.randomUUID(), IdentityStatus.ACTIVE, 1L, now, now, null);
        // Only fixture setup is transactional; the save/login calls under test own their transactions.
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            users.save(user);
            credentials.save(IdentityCredential.create(user.getId(), user.getPublicId(), "local-only-hash", false));
        });
        return user;
    }

    private IdentityLoginState readState(IdentityUser user) {
        return states.findByUserId(user.getId()).orElseThrow();
    }

    private void assertOneStateRow() {
        assertThat(jdbc.queryForObject("select count(*) from " + database.table("identity_login_state"), Integer.class))
            .isEqualTo(1);
    }

    private static void awaitWrite(CountDownLatch write) {
        try {
            if (!write.await(10, TimeUnit.SECONDS)) {
                throw new AssertionError("Timed out waiting for the competing write");
            }
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while coordinating competing writes", failure);
        }
    }
}
