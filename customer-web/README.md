# QuinnBank Customer Web

Customer-facing demo internet banking frontend for QuinnBank Core.

## Run Locally

```powershell
pnpm install
pnpm dev
```

The app runs on `http://localhost:3000` by default.

## Customer Session Sign-in

The session flow needs the Spring Boot `session-auth` profile. The ordinary
`local` backend profile does not provide these endpoints. Configure a disposable
local PostgreSQL database containing the existing identity schema and an active
synthetic CUSTOMER identity. Registration alone leaves an identity pending activation.
The session profile validates that schema and migrates only its separate session/audit schema.

From the repository root, start the backend:

```powershell
.\gradlew.bat bootRun --args='--spring.profiles.active=session-auth'
```

In another terminal, from `customer-web` (Node.js 24):

```powershell
pnpm dev:session
```

Open `https://127.0.0.1:3000/login` and trust only your own development certificate.
This command explicitly enables `QUINNBANK_SESSION_PILOT=true`, binds Next.js to
loopback, and uses HTTPS for the Secure session cookie. Restart Next.js when changing
proxy configuration. A plain `pnpm dev` leaves the session proxy disabled.

The proxy forwards only `/api/v1/auth/csrf`, `/login`, `/me`, and `/logout` to
`127.0.0.1:8080`. `NEXT_PUBLIC_QUINNBANK_API_BASE_URL` does not configure this auth flow.
Cookies remain on the frontend origin; do not call the backend directly from browser JS.
An active session grants only `/me` and `/logout`, not access to banking APIs.

See [the pilot runbook](../docs/architecture/docs/architecture/customer-session-pilot.md)
for schema prerequisites, controls, testing and remaining rollout requirements.

## Backend Connection

Set the public API base URL when the Spring Boot backend is ready:

```env
NEXT_PUBLIC_QUINNBANK_API_BASE_URL=http://localhost:8080
```

The API client is isolated under `api/`. Existing backend routes are typed where
they exist. Missing banking workflows use synthetic mock data and TODO-marked
placeholder functions that do not mutate backend or local financial state.

## Security Notes

- Browser validation is only a usability layer.
- Financial commands must be authorized, validated, audited, idempotent, and
  posted by backend APIs.
- No secrets are stored in frontend source.
- Demo data is synthetic.
