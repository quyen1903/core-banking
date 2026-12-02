# Auth persistence and transaction tests

`AuthRegistrationTransactionTest` runs the production `AuthUseCaseConfiguration`,
transaction decorator, persistence adapters, mappers and Spring Data repositories
against PostgreSQL. Only password hashing is mocked. Spies delegate to the real
credential and login-state adapters and inject failures after flushes.

The four registration scenarios verify:

1. Successful registration commits one user, credential, and login state with shared keys.
2. PostgreSQL rejects an oversized synthetic password hash after the user has
   been flushed; the user insert is rolled back.
3. An unchecked exception after both inserts have been flushed rolls back both.
4. A failure after login state is flushed rolls back all three rows.

`IdentityLoginStatePersistenceIntegrationTest` reuses the same isolated fixture
and real adapters. Its nine scenarios verify insert followed by repeated updates,
returned versions, lock expiry and success timestamps, stale-success rejection
after a lockout, duplicate-create rejection, missing-row rejection, simultaneous
optimistic writes, serialized failed-attempt counting, successful login, and
counter persistence after a rejected password. The first scenario covers both
the insert/update sequence and returned versions.

There is no `@Transactional` on the test and no enclosing `TransactionTemplate`.
Assertions after the use-case call read the database outside the transaction.
This prevents a test-managed transaction from hiding a missing use-case boundary.
See [Spring's explanation of test-managed transactions](https://docs.spring.io/spring-framework/reference/testing/testcontext-framework/tx.html).

## Run against the configured Neon development database

From the repository root in PowerShell:

```powershell
$env:AUTH_TRANSACTION_TEST = 'true'
.\gradlew.bat test --tests '*AuthRegistrationTransactionTest' --tests '*IdentityLoginStatePersistenceIntegrationTest'
Remove-Item Env:AUTH_TRANSACTION_TEST
```

The fixture reads `CONNECTION_STRING`, `DB_USERNAME`, and `DB_PASSWORD` from the
existing ignored `.env`, using the application's Java properties-file format.
Environment variables with those names take precedence. Do not put credentials
on the command line or in this document. The test does not bootstrap the full
application or load its `application.yml`.

Use an authorized development/test Neon database, not production. The database
role needs permission to create a schema. Remote connections require TLS;
the existing JDBC URL's TLS parameters are preserved.

Each test context creates a fresh `auth_tx_<random UUID>` schema with three synthetic tables
from `src/test/resources/auth-transaction-schema.sql`. Hibernate uses `validate`
and this explicit default schema. Every JDBC query also qualifies its table
with that schema, so no query relies on the connection pool's `search_path`.
The application's existing auth tables are not cleared, dropped, or used.
See [PostgreSQL schema namespaces](https://www.postgresql.org/docs/current/ddl-schemas.html).

At teardown, the fixture drops login state, credential, user, then its schema
in a transaction, without `CASCADE`. Cleanup failure fails the suite. A forcibly
killed process or network outage can leave the synthetic schema behind; only
remove the generated schema belonging to that run after inspecting it.

The expected result is **13 tests, 0 failures, 0 skipped** across the two suites
in `build/test-results/test/`.
Without `AUTH_TRANSACTION_TEST=true`, the suite is skipped; a successful Gradle
invocation in that case does **not** prove transaction behavior.

## Optional local PostgreSQL instead

If Docker is installed, start a disposable instance using the
[official PostgreSQL image](https://hub.docker.com/_/postgres):

```powershell
docker run --detach --rm --name quinnbank-auth-tx-test --publish 127.0.0.1:55440:5432 --env POSTGRES_DB=auth_transaction_test --env POSTGRES_USER=auth_test --env POSTGRES_PASSWORD=local-only postgres:17
docker exec quinnbank-auth-tx-test pg_isready -U auth_test -d auth_transaction_test
```

Once `pg_isready` reports that the server is accepting connections:

```powershell
$env:AUTH_TRANSACTION_TEST = 'true'
$env:AUTH_TEST_DB_PORT = '55440'
.\gradlew.bat test --tests '*AuthRegistrationTransactionTest' --tests '*IdentityLoginStatePersistenceIntegrationTest'
```

Setting `AUTH_TEST_DB_PORT` selects the fixed local test database and synthetic
credentials instead of `.env`. No Docker or Testcontainers dependency is
required by the Java tests. Leave this variable unset to use Neon.

After the Docker-based run, discard the test container and its temporary data:

```powershell
docker stop quinnbank-auth-tx-test
Remove-Item Env:AUTH_TEST_DB_PORT
Remove-Item Env:AUTH_TRANSACTION_TEST
```

## Scope

These suites verify registration commit/rollback, shared login-state saves,
optimistic conflicts, concurrent failed attempts, and the current entity mappings.
They do not verify migrations, concurrent registrations, HTTP/session handling,
identity-disable/credential-reset races, password strength/Argon2, or audit
atomicity. Registration does not currently persist an audit record. The fixture
must contain synthetic data only and must never target production.
