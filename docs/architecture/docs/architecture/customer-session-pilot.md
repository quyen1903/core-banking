# Customer session pilot

This R3 authentication pilot lets an active CUSTOMER identity read its own public
identity reference and sign out. It does not grant CIF, account, payment, or staff
access. Run it only on loopback with synthetic identities; do not expose it through
a tunnel, shared proxy, or customer-facing deployment.

## Run locally

Use JDK 25, Node.js 24 and a disposable local PostgreSQL database. Configure the
existing `CONNECTION_STRING`, `DB_USERNAME` and `DB_PASSWORD` locally. The existing
identity/business schema must already match the JPA mappings: this checkout lacks
its complete migration history, and the pilot deliberately uses `ddl-auto=validate`.
It does not baseline that schema, generate missing identity tables, or activate users.
An already activated synthetic CUSTOMER must come from trusted provisioning;
registration by itself leaves the identity `PENDING_ACTIVATION`.

From the repository root:

```powershell
.\gradlew.bat bootRun --args='--spring.profiles.active=session-auth'
```

In another terminal:

```powershell
cd customer-web
pnpm dev:session
```

Open `https://127.0.0.1:3000/login`. Trust only your own development certificate.
The frontend command enables `QUINNBANK_SESSION_PILOT=true`, binds to loopback,
disables Next telemetry for that process, and starts HTTPS for Secure cookies.
It may create local development certificate files, which must remain ignored.
The backend binds to loopback and refuses combinations with `local` or shared
environment profiles. Plain `pnpm dev` does not enable the session proxy.

The Next server forwards four fixed paths to `http://127.0.0.1:8080`; browser
credentials stay on the frontend origin. `NEXT_PUBLIC_QUINNBANK_API_BASE_URL` is
not used for session authentication. Successful login goes to `/session`.
The existing dashboard remains a synthetic demo.

## HTTP contract

| Method and path under `/api/v1/auth` | Behavior |
| --- | --- |
| `GET /csrf` | Public bootstrap. Start/reuse an anonymous session; return `headerName` and the Spring Security CSRF token. |
| `POST /login` | JSON `username`/`password`, cookie and CSRF header required. Return only `publicUserId`; rotate the session ID and clear the previous CSRF secret. |
| `GET /me` | Return only the authenticated caller's `publicUserId`; anonymous/expired sessions receive 401. No caller-supplied identity is accepted. |
| `POST /logout` | Fetch `/csrf` again after login. A valid cookie and CSRF header are required. Invalidate the session before recording logout evidence; return 204 only when both complete. |

Wrong credentials, inactive identities and locked identities receive the same
401 response. After a correct password, staff receive `MFA_REQUIRED` and customers
requiring a password change receive `PASSWORD_CHANGE_REQUIRED`, both with 403
and no authenticated session. JSON/field validation returns 400, oversized
Content-Length returns 413, and rate limits return 429. Streamed JSON is also
bounded to 16 KiB. Errors never echo credentials, SQL, or protected identity state.

The host-only `SESSION` cookie is Secure, HttpOnly and SameSite=Lax. Session IDs
are not returned in JSON, stored by browser JS, or accepted through URL rewriting.
Spring Session enforces 15 minutes idle expiry; each authenticated request also
checks an 8-hour absolute lifetime, active customer identity, lock state,
credential version, forced password change, and security version before authorization.
Every other backend route is denied in this profile, including registration.

## Transactions, audit and abuse controls

Password hashing uses the existing Spring Argon2 adapter outside any caller
transaction. Before success, a short independent transaction locks identity,
credential and login state in that order, rechecks versions and eligibility,
updates the domain login state and appends an audit event. Failure counters and
denial evidence commit independently of the exception returned to the caller.
The existing six-failure/15-minute lockout policy remains in the domain.

Audit stores an event UUID, UTC timestamp, optional public identity reference,
decision/action and server-generated correlation UUID. It does not store usernames,
passwords, hashes, CSRF values or cookies. `PASSWORD_AUTHENTICATED` records the
credential decision, not proof that a later session database write or HTTP response
succeeded. Required audit/state persistence failures do not return success.
`X-Request-Id` and error correlation IDs support diagnosis without credential logs.

The isolated process admits at most 120 CSRF bootstraps and 20 login requests per
minute, with at most two concurrent login requests. These are bounded global
limits for the local pilot, not a distributed or production abuse-control design.

## Storage and rollout

Spring Session JDBC uses PostgreSQL. Flyway applies the additive
`db/session/V2026120401__create_customer_sessions.sql` migration to a separate
`quinnbank_session` schema with its own history. It creates session, session-attribute
and authentication-audit tables only. Existing identity tables and their unknown
migration history remain untouched. No automatic baseline, repair or clean is used.
If `quinnbank_session` already contains unmanaged objects, resolve ownership/history
before enabling the profile; do not baseline an unknown schema.

New-table creation needs schema-creation permissions and does not backfill existing
business tables. Review grants and the migration before any deployment. Only the
application's insert capability writes audit evidence; deployment must give the
runtime audit role insert-only privileges and separate migration ownership.
Database administrators remain a trust boundary; this change does not provision
tamper-evident storage, retention or privileged-access governance.

Only minimal principal/version/time fields, framework SecurityContext and CSRF state
are serialized into the session store. Treat this database as credential material:
untrusted principals must never write serialized session attributes. Protect backups
and require TLS outside loopback. Spring Session's default cleanup deletes expired
sessions/attributes every minute; monitor cleanup failures and PostgreSQL load.

To stop the pilot, stop the session frontend/backend and revoke pilot sessions before
re-enabling. Preserve audit history; do not drop the schema as a runtime rollback.
Before shared rollout, complete owner eligibility, MFA/step-up, shared rate limiting,
business authorization, database grants, audit retention/monitoring and release review.

## Dependency decision

`org.springframework.session:spring-session-jdbc` is a security-sensitive platform
dependency (L3, with session controls reviewed as R3). It is Apache-2.0, maintained by
Spring, resolved from the existing repositories, and managed by the Boot BOM; the
resolved JDBC and core modules are both 4.1.0. It reuses Spring JDBC/transactions and
the existing PostgreSQL driver. The servlet container's memory-only sessions do not
provide the selected durable, revocable PostgreSQL store. No new external service,
telemetry destination, custom token format, cryptography or HTTP SDK is introduced.
Only the explicit `session-auth` configuration enables the library. Upgrades follow
the Boot BOM and require session serialization/schema tests; removal requires
revoking existing sessions. A Gradle dependency report is available; a vulnerability
scanner/SBOM and formal shared-environment approval are not provided by this change.

Primary references: [Spring Security CSRF](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html),
[explicit session persistence](https://docs.spring.io/spring-security/reference/servlet/authentication/session-management.html),
[Spring Session JDBC](https://docs.spring.io/spring-session/reference/configuration/jdbc.html).

## Verification

Local unit, MVC/security-filter, configuration and client tests:

```powershell
.\gradlew.bat test --tests '*CustomerSession*Test' --tests '*SessionLoginDecisionServiceTest' --tests '*BoundedLoginRequestTest' --tests '*AuthCommandServiceTest' --tests '*AuthTimestampMappingTest'
cd customer-web
pnpm test:auth
pnpm typecheck
pnpm lint
```

These cover CSRF denial, session/CSRF rotation, safe login failures, staff/password-change
denial, protected-route isolation, logout/invalidation, audit failure, expiry/version
checks, rate/body limits, profile isolation, cookie flags and same-origin proxy behavior.
MVC tests use the real filters with a mocked application port; application tests cover
the decision rules separately. They do not prove PostgreSQL persistence or a browser flow.

For the opt-in database suite, provision an otherwise disposable PostgreSQL database
named `session_http_test` on loopback with the synthetic role/password
`session_test` / `local-only`. It must not contain a `quinnbank_session` schema.
Run this suite alone against that database, never concurrently with another run:

```powershell
$env:SESSION_TEST_DB_PORT = '5432'
.\gradlew.bat test --tests '*SessionPersistenceIntegrationTest'
Remove-Item Env:SESSION_TEST_DB_PORT
```

The fixture never reads `.env` or the application datasource. It creates a fresh
identity test schema and applies the real session migration, then checks real Argon2,
commit/rollback, concurrent failed attempts, audit atomicity, JDBC serialization,
ID rotation, revocation and idle expiry. Cleanup drops only its owned tables/schemas,
without CASCADE. Missing `SESSION_TEST_DB_PORT` skips the suite; a skipped suite is
not evidence that these database behaviors passed. An interrupted run may leave test
schemas that require inspection before reuse. No CI database provisioning is included.
