import { createServer as createHttpServer } from "node:http";
import { resolveDownloadSelection, validateProvider, MAX_PROVIDER_COUNT } from "@sonora/contracts";

const MAX_BODY_BYTES = 64 * 1024;

function sendJson(response, status, payload) {
  response.writeHead(status, {
    "content-type": "application/json; charset=utf-8",
    "cache-control": "no-store",
    "x-content-type-options": "nosniff"
  });
  response.end(JSON.stringify(payload));
}

async function readJson(request) {
  let size = 0;
  const chunks = [];
  for await (const chunk of request) {
    size += chunk.length;
    if (size > MAX_BODY_BYTES) throw Object.assign(new Error("Request body too large"), { statusCode: 413 });
    chunks.push(chunk);
  }
  try {
    return JSON.parse(Buffer.concat(chunks).toString("utf8"));
  } catch {
    throw Object.assign(new Error("Request body must be valid JSON"), { statusCode: 400 });
  }
}

export function createServer({ providers = [], allowedOrigins = ["http://localhost:5173", "http://127.0.0.1:5173", "http://localhost:3000", "http://127.0.0.1:3000"] } = {}) {
  if (!Array.isArray(providers) || providers.length > MAX_PROVIDER_COUNT) {
    throw new TypeError("Configured provider catalog is invalid");
  }
  providers.forEach(validateProvider);

  return createHttpServer(async (request, response) => {
    const origin = request.headers.origin;
    if (origin && allowedOrigins.includes(origin)) {
      response.setHeader("access-control-allow-origin", origin);
      response.setHeader("vary", "Origin");
      response.setHeader("access-control-allow-methods", "GET, POST, OPTIONS");
      response.setHeader("access-control-allow-headers", "content-type");
    }
    if (request.method === "OPTIONS") {
      return response.writeHead(origin && allowedOrigins.includes(origin) ? 204 : 403).end();
    }
    const url = new URL(request.url ?? "/", "http://127.0.0.1");
    if (request.method === "GET" && url.pathname === "/health") {
      return sendJson(response, 200, { status: "ok", service: "sonora-api" });
    }
    if (request.method === "GET" && url.pathname === "/v1/providers") {
      return sendJson(response, 200, { providers });
    }
    if (request.method === "POST" && url.pathname === "/v1/download/resolve") {
      try {
        const body = await readJson(request);
        const selection = resolveDownloadSelection(providers, body.preference);
        if (!selection) return sendJson(response, 404, { error: "No advertised provider quality is available" });
        return sendJson(response, 200, { selection });
      } catch (error) {
        return sendJson(response, error.statusCode ?? 400, { error: error.message ?? "Invalid request" });
      }
    }
    return sendJson(response, 404, { error: "Not found" });
  });
}

export function startServer() {
  const port = Number.parseInt(process.env.PORT ?? "4317", 10);
  const host = process.env.HOST ?? "127.0.0.1";
  const server = createServer();
  server.listen(port, host, () => {
    process.stdout.write(`Sonora API listening on http://${host}:${port}\n`);
  });
  return server;
}

if (import.meta.url === `file://${process.argv[1]}`) startServer();
