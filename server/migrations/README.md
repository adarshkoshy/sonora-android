# Database migrations

The API uses PostgreSQL. Set `DATABASE_URL` to a PostgreSQL connection string, then run:

```sh
npm run db:migrate
```

Migrations are applied transactionally and recorded in `schema_migrations`. A PostgreSQL advisory transaction lock prevents concurrent application of the same migration. Migration files are append-only after release; add a new numbered SQL file and register it in `src/migrate.ts` rather than editing an applied migration.

The schema stores normalized account identities, optional password hashes, hashed opaque sessions, revocable device registrations, provider-neutral playlist references, and per-user sync cursors. The API now implements password registration/login, bearer-session validation/revocation, and authenticated device registration/listing/revocation. Session refresh-token rotation, email verification, and OAuth are not implemented.

 
Migration `002_password_credentials.sql` adds an optional password hash for accounts created before password sign-in is enabled. New registrations store scrypt-derived hashes; plaintext passwords are never persisted.
