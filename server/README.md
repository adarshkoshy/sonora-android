# Sonora API

Node.js + TypeScript + Fastify API scaffold.

## Development

- Use Node.js 22 or newer.
- Run `npm install` in this directory.
- Run `npm run dev`.
- Health check: http://localhost:3000/api/v1/health

Environment variables:

- `HOST` — bind address (default `127.0.0.1`).
- `PORT` — port (default `3000`).
- `WEB_ORIGIN` — exact allowed browser origin (default `http://localhost:5173`).

Only the unauthenticated health endpoint exists at this stage. Authentication, persistence, provider access, and remote playback are intentionally not stubbed.

 
## PostgreSQL

Set `DATABASE_URL` to a PostgreSQL connection string and apply the initial schema:

```sh
npm run db:migrate
```

The migration creates account, hashed-session, revocable-device, playlist, playlist-track, and sync-cursor tables. It does not enable login or expose these resources over HTTP. Do not put database credentials in `VITE_*` variables or commit them.

 
## Authentication and device API

After applying migrations, set `DATABASE_URL` before starting the API. The API exposes `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `GET /api/v1/auth/me`, `POST /api/v1/auth/logout`, and authenticated `/api/v1/devices` routes. Use the returned opaque token only in an `Authorization: Bearer` header. Registration/login are rate-limited. Passwords are scrypt-hashed and session token digests are stored in PostgreSQL.

For local development, keep `DATABASE_URL` server-side; never use a `VITE_*` variable for database credentials. Production must use HTTPS.