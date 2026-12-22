import Fastify, { type FastifyInstance } from "fastify";
import cors from "@fastify/cors";
import { z } from "zod";

const environmentSchema = z.object({
  WEB_ORIGIN: z.string().url().default("http://localhost:5173"),
});

export type SonoraApiOptions = {
  webOrigin?: string;
  logger?: boolean;
};

export async function buildApp(options: SonoraApiOptions = {}): Promise<FastifyInstance> {
  const environment = environmentSchema.parse({
    WEB_ORIGIN: options.webOrigin,
  });
  const app = Fastify({
    logger: options.logger ?? false,
    bodyLimit: 1_048_576,
  });

  await app.register(cors, {
    origin: environment.WEB_ORIGIN,
    methods: ["GET", "OPTIONS"],
  });

  app.get("/api/v1/health", async () => ({
    status: "ok",
    service: "sonora-api",
    apiVersion: "v1",
  }));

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
