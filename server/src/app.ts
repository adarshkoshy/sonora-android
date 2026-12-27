import Fastify, { type FastifyInstance, type FastifyReply, type FastifyRequest } from "fastify";
import cors from "@fastify/cors";
import rateLimit from "@fastify/rate-limit";
import { z } from "zod";
import type { AuthRepository, Device, PublicUser } from "./auth-repository.js";
import type { CatalogRepository } from "./catalog-repository.js";
import { createSessionToken, hashPassword, hashSessionToken, verifyPassword } from "./auth-crypto.js";

const environmentSchema = z.object({
  WEB_ORIGIN: z.string().url().default("http://localhost:5173"),
});
const registerSchema = z.object({
  email: z.string().trim().email().max(254),
  password: z.string().min(12).max(128),
  displayName: z.string().trim().min(1).max(120).optional(),
});
const loginSchema = z.object({
  email: z.string().trim().email().max(254),
  password: z.string().min(1).max(128),
});
const deviceSchema = z.object({
  name: z.string().trim().min(1).max(120),
  platform: z.enum(["android", "web", "desktop"]),
});
const playlistSchema = z.object({
  title: z.string().trim().min(1).max(160),
  description: z.string().trim().max(2000).nullable().optional(),
});
const playlistTracksSchema = z.object({
  tracks: z.array(z.object({
    provider: z.string().trim().min(1).max(80),
    providerTrackId: z.string().trim().min(1).max(512),
    metadata: z.record(z.unknown()).default({}),
  })).max(5000),
});
const syncCursorSchema = z.object({ cursor: z.string().max(4096).nullable() });
const SESSION_TTL_MS = 30 * 24 * 60 * 60 * 1000;

export type SonoraApiOptions = {
  webOrigin?: string;
  logger?: boolean;
  authRepository?: AuthRepository;
  catalogRepository?: CatalogRepository;
};

declare module "fastify" {
  interface FastifyRequest {
    authenticatedUser: PublicUser | null;
    sessionTokenHash: string | null;
  }
}

function publicUser(user: PublicUser) {
  return { id: user.id, email: user.email, displayName: user.displayName };
}

function sendError(reply: FastifyReply, status: number, code: string, message: string) {
  return reply.code(status).send({ error: { code, message } });
}

export async function buildApp(options: SonoraApiOptions = {}): Promise<FastifyInstance> {
  const environment = environmentSchema.parse({ WEB_ORIGIN: options.webOrigin });
  const app = Fastify({ logger: options.logger ?? false, bodyLimit: 1_048_576 });
  const repository = options.authRepository;
  const catalog = options.catalogRepository;

  app.decorateRequest("authenticatedUser", null);
  app.decorateRequest("sessionTokenHash", null);

  await app.register(cors, {
    origin: environment.WEB_ORIGIN,
    methods: ["GET", "POST", "PUT", "DELETE", "OPTIONS"],
    allowedHeaders: ["Content-Type", "Authorization"],
  });
  await app.register(rateLimit, { global: false });

  app.get("/api/v1/health", async () => ({
    status: "ok",
    service: "sonora-api",
    apiVersion: "v1",
  }));

  const requireRepository = (reply: FastifyReply): AuthRepository | null => {
    if (!repository) {
      sendError(reply, 503, "AUTH_UNAVAILABLE", "Authentication storage is not configured");
      return null;
    }
    return repository;
  };

  const authenticate = async (request: FastifyRequest, reply: FastifyReply) => {
    const repo = requireRepository(reply);
    if (!repo) return;
    const authorization = request.headers.authorization;
    const match = authorization?.match(/^Bearer ([A-Za-z0-9_-]{40,100})$/);
    if (!match) {
      sendError(reply, 401, "UNAUTHENTICATED", "A valid bearer session is required");
      return;
    }
    const tokenHash = hashSessionToken(match[1]!);
    const user = await repo.findActiveSession(tokenHash);
    if (!user) {
      sendError(reply, 401, "UNAUTHENTICATED", "A valid bearer session is required");
      return;
    }
    request.authenticatedUser = user;
    request.sessionTokenHash = tokenHash;
  };

  app.post("/api/v1/auth/register", {
    config: { rateLimit: { max: 5, timeWindow: "1 minute" } },
  }, async (request, reply) => {
    const repo = requireRepository(reply);
    if (!repo) return;
    const parsed = registerSchema.safeParse(request.body);
    if (!parsed.success) return sendError(reply, 400, "VALIDATION_ERROR", "Registration details are invalid");

    const email = parsed.data.email.toLowerCase();
    const passwordHash = await hashPassword(parsed.data.password);
    const user = await repo.createUser(email, parsed.data.displayName ?? null, passwordHash);
    if (!user) return sendError(reply, 409, "ACCOUNT_EXISTS", "An account with that email already exists");

    const token = createSessionToken();
    await repo.createSession(user.id, hashSessionToken(token), new Date(Date.now() + SESSION_TTL_MS));
    return reply.code(201).send({
      user: publicUser(user),
      accessToken: token,
      tokenType: "Bearer",
      expiresIn: SESSION_TTL_MS / 1000,
    });
  });

  app.post("/api/v1/auth/login", {
    config: { rateLimit: { max: 5, timeWindow: "1 minute" } },
  }, async (request, reply) => {
    const repo = requireRepository(reply);
    if (!repo) return;
    const parsed = loginSchema.safeParse(request.body);
    if (!parsed.success) return sendError(reply, 400, "VALIDATION_ERROR", "Login details are invalid");

    const user = await repo.findUserByEmail(parsed.data.email.toLowerCase());
    const valid = user?.passwordHash
      ? await verifyPassword(parsed.data.password, user.passwordHash)
      : false;
    if (!user || !valid) return sendError(reply, 401, "INVALID_CREDENTIALS", "Email or password is incorrect");

    const token = createSessionToken();
    await repo.createSession(user.id, hashSessionToken(token), new Date(Date.now() + SESSION_TTL_MS));
    return reply.send({
      user: publicUser(user),
      accessToken: token,
      tokenType: "Bearer",
      expiresIn: SESSION_TTL_MS / 1000,
    });
  });

  app.get("/api/v1/auth/me", { preHandler: authenticate }, async (request, reply) => {
    if (!request.authenticatedUser) return;
    return reply.send({ user: publicUser(request.authenticatedUser) });
  });

  app.post("/api/v1/auth/logout", { preHandler: authenticate }, async (request, reply) => {
    if (!repository || !request.sessionTokenHash) return;
    await repository.revokeSession(request.sessionTokenHash);
    return reply.code(204).send();
  });

  app.get("/api/v1/devices", { preHandler: authenticate }, async (request, reply) => {
    if (!repository || !request.authenticatedUser) return;
    const devices = await repository.listDevices(request.authenticatedUser.id);
    return reply.send({ devices });
  });

  app.post("/api/v1/devices", { preHandler: authenticate }, async (request, reply) => {
    if (!repository || !request.authenticatedUser) return;
    const parsed = deviceSchema.safeParse(request.body);
    if (!parsed.success) return sendError(reply, 400, "VALIDATION_ERROR", "Device details are invalid");
    const device: Device = await repository.createDevice(
      request.authenticatedUser.id,
      parsed.data.name,
      parsed.data.platform,
    );
    return reply.code(201).send({ device });
  });

  app.delete("/api/v1/devices/:deviceId", { preHandler: authenticate }, async (request, reply) => {
    if (!repository || !request.authenticatedUser) return;
    const params = z.object({ deviceId: z.string().uuid() }).safeParse(request.params);
    if (!params.success) return sendError(reply, 400, "VALIDATION_ERROR", "Device ID is invalid");
    const revoked = await repository.revokeDevice(request.authenticatedUser.id, params.data.deviceId);
    if (!revoked) return sendError(reply, 404, "DEVICE_NOT_FOUND", "Device does not exist or is already revoked");
    return reply.code(204).send();
  });


  const requireCatalog = (reply: FastifyReply): CatalogRepository | null => {
    if (!catalog) {
      sendError(reply, 503, "CATALOG_UNAVAILABLE", "Catalog storage is not configured");
      return null;
    }
    return catalog;
  };

  app.get("/api/v1/playlists", { preHandler: authenticate }, async (request, reply) => {
    if (!request.authenticatedUser) return;
    const repo = requireCatalog(reply);
    if (!repo) return;
    return reply.send({ playlists: await repo.listPlaylists(request.authenticatedUser.id) });
  });

  app.post("/api/v1/playlists", { preHandler: authenticate }, async (request, reply) => {
    if (!request.authenticatedUser) return;
    const repo = requireCatalog(reply);
    if (!repo) return;
    const parsed = playlistSchema.safeParse(request.body);
    if (!parsed.success) return sendError(reply, 400, "VALIDATION_ERROR", "Playlist details are invalid");
    const playlist = await repo.createPlaylist(
      request.authenticatedUser.id, parsed.data.title, parsed.data.description ?? null,
    );
    return reply.code(201).send({ playlist });
  });

  app.get("/api/v1/playlists/:playlistId", { preHandler: authenticate }, async (request, reply) => {
    if (!request.authenticatedUser) return;
    const repo = requireCatalog(reply);
    if (!repo) return;
    const params = z.object({ playlistId: z.string().uuid() }).safeParse(request.params);
    if (!params.success) return sendError(reply, 400, "VALIDATION_ERROR", "Playlist ID is invalid");
    const playlist = await repo.getPlaylist(request.authenticatedUser.id, params.data.playlistId);
    if (!playlist) return sendError(reply, 404, "PLAYLIST_NOT_FOUND", "Playlist does not exist");
    return reply.send({ playlist });
  });

  app.put("/api/v1/playlists/:playlistId/tracks", { preHandler: authenticate }, async (request, reply) => {
    if (!request.authenticatedUser) return;
    const repo = requireCatalog(reply);
    if (!repo) return;
    const params = z.object({ playlistId: z.string().uuid() }).safeParse(request.params);
    const parsed = playlistTracksSchema.safeParse(request.body);
    if (!params.success || !parsed.success) {
      return sendError(reply, 400, "VALIDATION_ERROR", "Playlist tracks are invalid");
    }
    const playlist = await repo.replacePlaylistTracks(
      request.authenticatedUser.id, params.data.playlistId, parsed.data.tracks,
    );
    if (!playlist) return sendError(reply, 404, "PLAYLIST_NOT_FOUND", "Playlist does not exist");
    return reply.send({ playlist });
  });

  app.get("/api/v1/sync/cursors/:scope", { preHandler: authenticate }, async (request, reply) => {
    if (!request.authenticatedUser) return;
    const repo = requireCatalog(reply);
    if (!repo) return;
    const params = z.object({ scope: z.string().trim().min(1).max(120) }).safeParse(request.params);
    if (!params.success) return sendError(reply, 400, "VALIDATION_ERROR", "Sync scope is invalid");
    return reply.send({ sync: await repo.getSyncCursor(request.authenticatedUser.id, params.data.scope) });
  });

  app.put("/api/v1/sync/cursors/:scope", { preHandler: authenticate }, async (request, reply) => {
    if (!request.authenticatedUser) return;
    const repo = requireCatalog(reply);
    if (!repo) return;
    const params = z.object({ scope: z.string().trim().min(1).max(120) }).safeParse(request.params);
    const parsed = syncCursorSchema.safeParse(request.body);
    if (!params.success || !parsed.success) {
      return sendError(reply, 400, "VALIDATION_ERROR", "Sync cursor is invalid");
    }
    const sync = await repo.putSyncCursor(request.authenticatedUser.id, params.data.scope, parsed.data.cursor);
    return reply.send({ sync });
  });

  app.setNotFoundHandler((request, reply) =>
    reply.code(404).send({
      error: {
        code: "NOT_FOUND",
        message: "The requested API route does not exist",
        requestId: request.id,
      },
    }),
  );

  return app;
}
