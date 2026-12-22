# Database migrations

The API uses PostgreSQL. Set `DATABASE_URL` to a PostgreSQL connection string, then run:

```sh
npm run db:migrate
```

Migrations are applied transactionally and recorded in `schema_migrations`. A PostgreSQL advisory transaction lock prevents concurrent application of the same migration. Migration files are append-only after release; add a new numbered SQL file and register it in `src/migrate.ts` rather than editing an applied migration.

The initial schema stores normalized account identities, hashed opaque sessions, revocable device registrations, provider-neutral playlist references, and per-user sync cursors. It does not yet expose authentication or playlist HTTP endpoints. Session token generation, hashing, rotation, authorization checks, and password/OAuth flows must be implemented and tested before enabling those routes.

 
Migration `002_password_credentials.sql` adds an optional password hash for accounts created before password sign-in is enabled. New registrations store scrypt-derived hashes; plaintext passwords are never persisted.
