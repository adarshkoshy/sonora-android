import type { Pool } from "pg";

export type Playlist = {
  id: string;
  title: string;
  description: string | null;
  createdAt: string;
  updatedAt: string;
  tracks: PlaylistTrack[];
};
export type PlaylistTrack = {
  position: number;
  provider: string;
  providerTrackId: string;
  metadata: Record<string, unknown>;
};
export type CatalogRepository = {
  listPlaylists(userId: string): Promise<Playlist[]>;
  getPlaylist(userId: string, playlistId: string): Promise<Playlist | null>;
  createPlaylist(userId: string, title: string, description: string | null): Promise<Playlist>;
  replacePlaylistTracks(userId: string, playlistId: string, tracks: Omit<PlaylistTrack, "position">[]): Promise<Playlist | null>;
  getSyncCursor(userId: string, scope: string): Promise<{ cursor: string | null; updatedAt: string } | null>;
  putSyncCursor(userId: string, scope: string, cursor: string | null): Promise<{ cursor: string | null; updatedAt: string }>;
};

export function createPostgresCatalogRepository(pool: Pool): CatalogRepository {
  async function loadPlaylist(userId: string, playlistId: string): Promise<Playlist | null> {
    const result = await pool.query<{
      id: string; title: string; description: string | null; created_at: Date; updated_at: Date;
    }>("SELECT id, title, description, created_at, updated_at FROM playlists WHERE id = $1 AND user_id = $2", [playlistId, userId]);
    const row = result.rows[0];
    if (!row) return null;
    const tracks = await pool.query<{
      position: number; provider: string; provider_track_id: string; metadata: Record<string, unknown>;
    }>("SELECT position, provider, provider_track_id, metadata FROM playlist_tracks WHERE playlist_id = $1 ORDER BY position", [playlistId]);
    return {
      id: row.id, title: row.title, description: row.description,
      createdAt: row.created_at.toISOString(), updatedAt: row.updated_at.toISOString(),
      tracks: tracks.rows.map((track) => ({
        position: track.position, provider: track.provider,
        providerTrackId: track.provider_track_id, metadata: track.metadata,
      })),
    };
  }

  return {
    async listPlaylists(userId) {
      const result = await pool.query<{ id: string }>(
        "SELECT id FROM playlists WHERE user_id = $1 ORDER BY updated_at DESC, id", [userId],
      );
      const playlists = await Promise.all(result.rows.map((row) => loadPlaylist(userId, row.id)));
      return playlists.filter((playlist): playlist is Playlist => playlist !== null);
    },
    getPlaylist: loadPlaylist,
    async createPlaylist(userId, title, description) {
      const result = await pool.query<{ id: string }>(
        "INSERT INTO playlists (user_id, title, description) VALUES ($1, $2, $3) RETURNING id",
        [userId, title, description],
      );
      return (await loadPlaylist(userId, result.rows[0]!.id))!;
    },
    async replacePlaylistTracks(userId, playlistId, tracks) {
      const client = await pool.connect();
      try {
        await client.query("BEGIN");
        const owned = await client.query("SELECT id FROM playlists WHERE id = $1 AND user_id = $2 FOR UPDATE", [playlistId, userId]);
        if (owned.rowCount === 0) {
          await client.query("ROLLBACK");
          return null;
        }
        await client.query("DELETE FROM playlist_tracks WHERE playlist_id = $1", [playlistId]);
        for (const [position, track] of tracks.entries()) {
          await client.query(
            "INSERT INTO playlist_tracks (playlist_id, position, provider, provider_track_id, metadata) VALUES ($1, $2, $3, $4, $5::jsonb)",
            [playlistId, position, track.provider, track.providerTrackId, JSON.stringify(track.metadata)],
          );
        }
        await client.query("UPDATE playlists SET updated_at = now() WHERE id = $1", [playlistId]);
        await client.query("COMMIT");
      } catch (error) {
        await client.query("ROLLBACK");
        throw error;
      } finally {
        client.release();
      }
      return loadPlaylist(userId, playlistId);
    },
    async getSyncCursor(userId, scope) {
      const result = await pool.query<{ cursor: string | null; updated_at: Date }>(
        "SELECT cursor, updated_at FROM sync_cursors WHERE user_id = $1 AND scope = $2", [userId, scope],
      );
      const row = result.rows[0];
      return row ? { cursor: row.cursor, updatedAt: row.updated_at.toISOString() } : null;
    },
    async putSyncCursor(userId, scope, cursor) {
      const result = await pool.query<{ cursor: string | null; updated_at: Date }>(
        `INSERT INTO sync_cursors (user_id, scope, cursor) VALUES ($1, $2, $3)
         ON CONFLICT (user_id, scope) DO UPDATE SET cursor = EXCLUDED.cursor, updated_at = now()
         RETURNING cursor, updated_at`, [userId, scope, cursor],
      );
      return { cursor: result.rows[0]!.cursor, updatedAt: result.rows[0]!.updated_at.toISOString() };
    },
  };
}
