# Local authentication and runtime configuration

MOAGONGGU uses the Spring Boot HTTP session for email and optional Kakao/Naver login. The browser requests `/api/auth/csrf` before mutations, sends `X-CSRF-TOKEN`, and includes the `JSESSIONID` cookie. The backend checks ownership and authorization. Supabase Auth is not part of this flow; Supabase Storage remains an optional image service.

## Local processes

Run PostgreSQL in an isolated local Docker volume and point only the backend process at it. Never use an existing development or hosted database for a demo reset. Flyway runs automatically at startup; `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` are required. V20 requires PostgreSQL `pg_trgm` creation permission.

Run Spring Boot on `localhost:8080` and Next.js on `localhost:3000`. Use the same hostname (`localhost`, not a mix of `localhost` and `127.0.0.1`) for both browser URLs so session cookies behave consistently. `NEXT_PUBLIC_BACKEND_API_URL` is the browser-visible API origin. Next.js reads it at build time, so rebuild the frontend if it changes. The defaults and example variables are in the root `.env.example`.

Backend variables are set in the backend process environment, not in Next.js `.env.local`:

| Variable | Purpose | Local default |
| --- | --- | --- |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL connection | Required; no default |
| `APP_FRONTEND_URL` | CORS origin and OAuth return URL | `http://localhost:3000` |
| `APP_BACKEND_URL` | OAuth callback base URL | `http://localhost:8080` |
| `SESSION_COOKIE_SECURE` | Session cookie Secure flag | `false` for local HTTP; set `true` with HTTPS |
| `KAKAO_CLIENT_ID`, `KAKAO_CLIENT_SECRET` | Optional Kakao login | Unset disables provider |
| `NAVER_CLIENT_ID`, `NAVER_CLIENT_SECRET` | Optional Naver login | Unset disables provider |
| `SMTP_ENABLED` and `SMTP_*` | Legacy PENDING-account verification mail | Unset disables mail |
| `SUPABASE_URL`, `SUPABASE_STORAGE_SECRET`, `SUPABASE_STORAGE_BUCKET` | Optional image uploads | Unset makes upload unavailable |

New email accounts become active immediately and can log in without SMTP. Existing PENDING accounts and verification APIs remain intact; resending mail requires configured SMTP. Password reset has no Spring implementation yet. Its old routes now lead back to login with an unavailable notice; they do not modify a Supabase Auth account.

OAuth provider credentials are optional. Without them the backend returns `503` from the provider authorization endpoints while email login remains available. Without Storage configuration, image upload returns `503`; image-dependent demo steps need an explicitly configured object store. Never put provider secrets or the Storage secret in `NEXT_PUBLIC_*` variables.

For a future HTTPS deployment, configure both app URLs, the provider callback allowlists, CORS, and `SESSION_COOKIE_SECURE=true` together. Keep CSRF enabled. Use a trusted reverse proxy for HTTPS termination and verify cookies in a browser before enabling real users.

The next Docker integration step still needs a Compose file, an isolated PostgreSQL volume, a backend image with Java 17, a Next.js image with Node.js, backend health/startup checks, and scoped environment injection. This step does not create or reset databases.
