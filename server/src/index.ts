import Fastify from "fastify";
import cors from "@fastify/cors";
import { z } from "zod";

const environment = z
  .object({
    HOST: z.string().default("127.0.0.1"),
    PORT: z.coerce.number().int().positive().default(3000),
    WEB_ORIGIN: z.string().url().default("http://localhost:5173"),
  })
  .parse(process.env);

const app = Fastify({
  logger: true,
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

await app.listen({
  host: environment.HOST,
  port: environment.PORT,
});
