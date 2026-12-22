import { z } from "zod";
import { buildApp } from "./app.js";

const environment = z
  .object({
    HOST: z.string().default("127.0.0.1"),
    PORT: z.coerce.number().int().positive().default(3000),
    WEB_ORIGIN: z.string().url().default("http://localhost:5173"),
  })
  .parse(process.env);

const app = await buildApp({
  webOrigin: environment.WEB_ORIGIN,
  logger: true,
});

await app.listen({
  host: environment.HOST,
  port: environment.PORT,
});
