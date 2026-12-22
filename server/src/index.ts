import { z } from "zod";
import { createDatabasePool } from "./database.js";
import { createPostgresAuthRepository } from "./auth-repository.js";
import { createPostgresCatalogRepository } from "./catalog-repository.js";
import { buildApp } from "./app.js";

const environment = z
  .object({
    HOST: z.string().default("127.0.0.1"),
    PORT: z.coerce.number().int().positive().default(3000),
    WEB_ORIGIN: z.string().url().default("http://localhost:5173"),
  })
  .parse(process.env);

const pool = process.env.DATABASE_URL ? createDatabasePool() : null;
const app = await buildApp({
  webOrigin: environment.WEB_ORIGIN,
  logger: true,
  authRepository: pool ? createPostgresAuthRepository(pool) : undefined,\n  catalogRepository: pool ? createPostgresCatalogRepository(pool) : undefined,
});

if (pool) {
  app.addHook("onClose", async () => pool.end());
}

await app.listen({
  host: environment.HOST,
  port: environment.PORT,
});
