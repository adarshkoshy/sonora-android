import { readFile } from "node:fs/promises";
import { resolve } from "node:path";
import { createDatabasePool } from "./database.js";

const migrationId = "001_initial_core";
const migrationPath = resolve(process.cwd(), "migrations", "001_initial_core.sql");

async function migrate(): Promise<void> {
  const pool = createDatabasePool();
  const sql = await readFile(migrationPath, "utf8");
  const client = await pool.connect();

  try {
    await client.query("BEGIN");
    await client.query("SELECT pg_advisory_xact_lock(736f6e6f7261)");
    await client.query(`
      CREATE TABLE IF NOT EXISTS schema_migrations (
        id text PRIMARY KEY,
        applied_at timestamptz NOT NULL DEFAULT now()
      )
    `);

    const existing = await client.query(
      "SELECT id FROM schema_migrations WHERE id = $1",
      [migrationId],
    );
    if (existing.rowCount === 0) {
      await client.query(sql);
      await client.query("INSERT INTO schema_migrations (id) VALUES ($1)", [migrationId]);
      console.info(`Applied migration: ${migrationId}`);
    } else {
      console.info(`Migration already applied: ${migrationId}`);
    }

    await client.query("COMMIT");
  } catch (error) {
    await client.query("ROLLBACK");
    throw error;
  } finally {
    client.release();
    await pool.end();
  }
}

migrate().catch((error: unknown) => {
  console.error("Database migration failed", error);
  process.exitCode = 1;
});
