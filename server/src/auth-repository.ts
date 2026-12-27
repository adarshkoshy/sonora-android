import type { Pool } from "pg";

export type PublicUser = { id: string; email: string; displayName: string | null };
export type Device = {
  id: string;
  name: string;
  platform: "android" | "web" | "desktop";
  createdAt: string;
  lastSeenAt: string | null;
};

export interface AuthRepository {
  createUser(email: string, displayName: string | null, passwordHash: string): Promise<PublicUser | null>;
  findUserByEmail(email: string): Promise<(PublicUser & { passwordHash: string | null }) | null>;
  createSession(userId: string, tokenHash: string, expiresAt: Date): Promise<void>;
  findActiveSession(tokenHash: string): Promise<PublicUser | null>;
  revokeSession(tokenHash: string): Promise<void>;
  listDevices(userId: string): Promise<Device[]>;
  createDevice(userId: string, name: string, platform: Device["platform"]): Promise<Device>;
  revokeDevice(userId: string, deviceId: string): Promise<boolean>;
}

export function createPostgresAuthRepository(pool: Pool): AuthRepository {
  return {
    async createUser(email, displayName, passwordHash) {
      const result = await pool.query<{
        id: string; email: string; display_name: string | null;
      }>(
        `INSERT INTO users (email, display_name, password_hash)
         VALUES ($1, $2, $3)
         ON CONFLICT (email) DO NOTHING
         RETURNING id, email, display_name`,
        [email, displayName, passwordHash],
      );
      const row = result.rows[0];
      return row ? { id: row.id, email: row.email, displayName: row.display_name } : null;
    },

    async findUserByEmail(email) {
      const result = await pool.query<{
        id: string; email: string; display_name: string | null; password_hash: string | null;
      }>(
        "SELECT id, email, display_name, password_hash FROM users WHERE email = $1",
        [email],
      );
      const row = result.rows[0];
      return row ? {
        id: row.id, email: row.email, displayName: row.display_name, passwordHash: row.password_hash,
      } : null;
    },

    async createSession(userId, tokenHash, expiresAt) {
      await pool.query(
        "INSERT INTO auth_sessions (user_id, token_hash, expires_at) VALUES ($1, $2, $3)",
        [userId, tokenHash, expiresAt],
      );
    },

    async findActiveSession(tokenHash) {
      const result = await pool.query<{
        id: string; email: string; display_name: string | null;
      }>(
        `UPDATE auth_sessions s SET last_used_at = now()
         FROM users u
         WHERE s.user_id = u.id AND s.token_hash = $1
           AND s.revoked_at IS NULL AND s.expires_at > now()
         RETURNING u.id, u.email, u.display_name`,
        [tokenHash],
      );
      const row = result.rows[0];
      return row ? { id: row.id, email: row.email, displayName: row.display_name } : null;
    },

    async revokeSession(tokenHash) {
      await pool.query(
        "UPDATE auth_sessions SET revoked_at = now() WHERE token_hash = $1 AND revoked_at IS NULL",
        [tokenHash],
      );
    },

    async listDevices(userId) {
      const result = await pool.query<{
        id: string; name: string; platform: Device["platform"];
        created_at: Date; last_seen_at: Date | null;
      }>(
        `SELECT id, name, platform, created_at, last_seen_at
         FROM devices WHERE user_id = $1 AND revoked_at IS NULL
         ORDER BY created_at DESC`,
        [userId],
      );
      return result.rows.map((row) => ({
        id: row.id, name: row.name, platform: row.platform,
        createdAt: row.created_at.toISOString(),
        lastSeenAt: row.last_seen_at?.toISOString() ?? null,
      }));
    },

    async createDevice(userId, name, platform) {
      const result = await pool.query<{
        id: string; name: string; platform: Device["platform"];
        created_at: Date; last_seen_at: Date | null;
      }>(
        `INSERT INTO devices (user_id, name, platform, last_seen_at)
         VALUES ($1, $2, $3, now())
         RETURNING id, name, platform, created_at, last_seen_at`,
        [userId, name, platform],
      );
      const row = result.rows[0]!;
      return {
        id: row.id, name: row.name, platform: row.platform,
        createdAt: row.created_at.toISOString(),
        lastSeenAt: row.last_seen_at?.toISOString() ?? null,
      };
    },

    async revokeDevice(userId, deviceId) {
      const result = await pool.query(
        `UPDATE devices SET revoked_at = now()
         WHERE id = $1 AND user_id = $2 AND revoked_at IS NULL`,
        [deviceId, userId],
      );
      return (result.rowCount ?? 0) > 0;
    },
  };
}
