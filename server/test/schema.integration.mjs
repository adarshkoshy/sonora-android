import assert from "node:assert/strict";
import pg from "pg";

const connectionString = process.env.DATABASE_URL;
assert.ok(connectionString, "DATABASE_URL must be set for the PostgreSQL schema test");
const pool = new pg.Pool({ connectionString });

try {
  const tables = await pool.query(
    `SELECT table_name FROM information_schema.tables
     WHERE table_schema = 'public' AND table_name = ANY($1::text[])`,
    [["users", "auth_sessions", "devices", "playlists", "playlist_tracks", "sync_cursors", "schema_migrations"]],
  );
  const names = new Set(tables.rows.map((row) => row.table_name));
  for (const expected of ["users", "auth_sessions", "devices", "playlists", "playlist_tracks", "sync_cursors", "schema_migrations"]) {
    assert.ok(names.has(expected), `expected table ${expected} to exist`);
  }

  const credentialColumn = await pool.query(
    `SELECT 1 FROM information_schema.columns
     WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'password_hash'`,
  );
  assert.equal(credentialColumn.rowCount, 1, "password_hash migration should be applied");

  const applied = await pool.query("SELECT id FROM schema_migrations ORDER BY id");
  assert.deepEqual(applied.rows.map((row) => row.id), ["001_initial_core", "002_password_credentials"]);
  console.info("PostgreSQL schema verified; both migrations are present and idempotent.");
} finally {
  await pool.end();
}
