# Customer session pilot

An active CUSTOMER may sign in to read their own public identity reference and sign out. Registration remains a separate operation and does not activate an identity or create a session. Obtain an already activated synthetic customer through a trusted provisioning process. No staff MFA, password-change, CIF lookup or financial permission is granted by this pilot. Do not enable it for customer traffic.

## Try the flow

Use a disposable PostgreSQL database. Configure the existing CONNECTION_STRING, DB_USERNAME and DB_PASSWORD locally. With JDK 25 run `./gradlew bootRun --args='--spring.profiles.active=session-auth'`. This profile binds to loopback by default. For the browser, run the Next app on the same host with `QUINNBANK_SESSION_PILOT=true pnpm exec next dev --experimental-https` from customer-web; open its HTTPS URL and trust only your own development certificate. The Next server proxies four fixed paths to loopback; browsers never send credentials cross-origin. The existing customer dashboard is still a synthetic demo. Successful sign-in goes to /session, which reads /me on load.

| Method and path under /api/v1/auth | Contract |
| --- | --- |
| GET /csrf | Start or reuse an anonymous session. Return JSON with headerName and token; retain the HttpOnly cookie. |
| POST /login | Send JSON with username and password, the cookie, and the CSRF header. 200 returns only publicUserId. Use the new cookie; the old ID is invalid. Wrong credentials, pending/locked identities: generic 401. A correct password requiring rotation or staff MFA: 403 with the next step and no authenticated session. |
| GET /me | Send only the cookie. 200 returns the caller's publicUserId; anonymous or expired sessions receive 401. |
| POST /logout | Fetch /csrf again after login and send its token and the current cookie. 204 invalidates the server session. Reusing the cookie gives 401 on /me. |

Browser JS does not store or read the session ID. It is an opaque, host-only SESSION cookie (Secure, HttpOnly, SameSite=Lax). Spring Security rotates both the ID and CSRF secret upon login. Sessions expire after 15 minutes idle or 8 hours from authentication; the security filter checks the authoritative active customer, lock, credential version, forced password change and security version. The check runs before authorization; new business endpoints also need explicit ownership and permission checks.

## Storage and operational boundaries

Spring Session JDBC (Boot BOM, 4.1.0, Apache-2.0, Maven Central) reuses PostgreSQL, replacing a node-local servlet session store without introducing token signing or a separate infrastructure service. The component is explicitly enabled in session-auth. Its framework-owned schema comes from the matching spring-session-jdbc PostgreSQL script; Flyway applies it plus audit_event only in this profile. No baseline-on-migrate or automatic repair. Existing non-empty schemas must have a reviewed, complete Flyway history before enabling this profile; do not baseline an unknown database. The default cleanup checks the indexed expiry column every minute and deletes expired sessions and attributes; monitor cleanup and PostgreSQL load as volume grows.

Only the identity reference, version snapshots, issue time, the framework authentication context and CSRF state are stored. Treat the session database as credential material; deny writes by untrusted principals, use TLS and restricted backups. A final locked identity/credential/state check, optimistic login-state update and password-success audit share one transaction. PASSWORD_AUTHENTICATED records a successful credential decision, not proof that the subsequent session store write reached the browser. Failed attempts commit independently, rejected logins are audited, and logout invalidates before writing audit; a required audit or state check failure does not produce a successful API result. Do not log request bodies, CSRF values or cookies. Keep audit write privileges insert-only at deployment, separate schema ownership, and monitor failed persistence; these privileges are not provisioned by the pilot.

To stop the pilot, remove its profile, remove the web proxy flag and revoke pilot sessions before re-enabling. Do not switch to the open local-development profile for shared environments. Preserve audit history. Before any shared rollout, implement owner/actor eligibility, MFA/step-up, shared rate limiting (including anonymous CSRF bootstrap), scoped authorization, and review the resolved dependency/SBOM and database grants.

## Reproducible test

Use an empty disposable PostgreSQL database named session_http_test on loopback, with the synthetic test role session_test / local-only. The test ignores the application's datasource credentials, creates a fresh randomly named schema, and drives a real servlet container, CSRF, Argon2, Flyway and Spring Session across separate HTTP requests. Destroy the disposable database after use. The Actions job provisions it automatically.

```sh
SESSION_TEST_DB_PORT=5432 ./gradlew test --tests '*SessionHttpIntegrationTest' --tests '*AuthCommandServiceTest'
```
