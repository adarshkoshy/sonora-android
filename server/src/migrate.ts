import { readFile } from "node:fs/promises";
import { resolve } from "node:path";
import { createDatabasePool } from "./database.js";

const migrations = [
  { id: "001_initial_core", file: "001_initial_core.sql" },
  { id: "002_password_credentials", file: "002_password_credentials.sql" },
] as const;

async function migrate(): Promise<void> {
  const pool = createDatabasePool();
  const client = await pool.connect();

  try {
    await client.query(`
      CREATE TABLE IF NOT EXISTS schema_migrations (
        id text PRIMARY KEY,
        applied_at timestamptz NOT NULL DEFAULT now()
      )
    `);

    for (const migration of migrations) {
      const sql = await readFile(resolve(process.cwd(), "migrations", migration.file), "utf8");
      await client.query("BEGIN");
      try {
        await client.query("SELECT pg_advisory_xact_lock(hashtext('sonora_schema_migrations')::bigint)");
        const existing = await client.query(
          "SELECT id FROM schema_migrations WHERE id = $1",
          [migration.id],
        );
        if (existing.rowCount === 0) {
          await client.query(sql);
          await client.query("INSERT INTO schema_migrations (id) VALUES ($1)", [migration.id]);
          console.info(`Applied migration: ${migration.id}`);
        } else {
          console.info(`Migration already applied: ${migration.id}`);
        }
        await client.query("COMMIT");
      } catch (error) {
        await client.query("ROLLBACK");
        throw error;
      }
    }
  } finally {
    client.release();
    await pool.end();
  }
}

migrate().catch((error: unknown) => {
  console.error("Database migration failed", error);
  process.exitCode = 1;
});
