import { timingSafeEqual } from "node:crypto";
import { readFileSync } from "node:fs";
import { createServer as createHttpServer } from "node:http";
import { createServer as createHttpsServer } from "node:https";
import { resolveDownloadSelection, validateProvider, MAX_PROVIDER_COUNT } from "@sonora/contracts";

const MAX_BODY_BYTES = 64 * 1024;
const MIN_API_TOKEN_LENGTH = 32;

function sendJson(response, status, payload) {
  response.writeHead(status, {
    "content-type": "application/json; charset=utf-8",
    "cache-control": "no-store",
    "x-content-type-options": "nosniff"
  });
  response.end(JSON.stringify(payload));
}

function readBearerToken(request) {
  const value = request.headers.authorization;
  if (typeof value !== "string" || !value.startsWith("Bearer ")) return null;
  return value.slice(7);
}

function tokenMatches(provided, expected) {
  if (typeof provided !== "string") return false;
  const left = Buffer.from(provided);
  const right = Buffer.from(expected);
  return left.length === right.length && timingSafeEqual(left, right);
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

export function createServer({
  providers = [],
  apiToken = null,
  allowedOrigins = ["http://localhost:5173", "http://127.0.0.1:5173", "http://localhost:3000", "http://127.0.0.1:3000"],
  tlsOptions = null
} = {}) {
  if (!Array.isArray(providers) || providers.length > MAX_PROVIDER_COUNT) {
    throw new TypeError("Configured provider catalog is invalid");
  }
  providers.forEach(validateProvider);
  if (apiToken !== null && (typeof apiToken !== "string" || apiToken.length < MIN_API_TOKEN_LENGTH)) {
    throw new TypeError(`API token must contain at least ${MIN_API_TOKEN_LENGTH} characters`);
  }

  const handler = async (request, response) => {
    const origin = request.headers.origin;
    if (origin && allowedOrigins.includes(origin)) {
      response.setHeader("access-control-allow-origin", origin);
      response.setHeader("vary", "Origin");
      response.setHeader("access-control-allow-methods", "GET, POST, OPTIONS");
      response.setHeader("access-control-allow-headers", "content-type, authorization");
    }
    if (request.method === "OPTIONS") {
      return response.writeHead(origin && allowedOrigins.includes(origin) ? 204 : 403).end();
    }
    const url = new URL(request.url ?? "/", "http://127.0.0.1");
    if (request.method === "GET" && url.pathname === "/health") {
      return sendJson(response, 200, { status: "ok", service: "sonora-api" });
    }

    if (apiToken && !tokenMatches(readBearerToken(request), apiToken)) {
      return sendJson(response, 401, { error: "A valid bearer token is required" });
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
  };

  return tlsOptions ? createHttpsServer(tlsOptions, handler) : createHttpServer(handler);
}

export function startServer() {
  const port = Number.parseInt(process.env.PORT ?? "4317", 10);
  const host = process.env.HOST ?? "127.0.0.1";
  const apiToken = process.env.SONORA_API_TOKEN ?? null;
  const isLoopback = host === "127.0.0.1" || host === "::1" || host === "localhost";
  let tlsOptions = null;

  if (!isLoopback) {
    const certFile = process.env.SONORA_TLS_CERT_FILE;
    const keyFile = process.env.SONORA_TLS_KEY_FILE;
    if (!apiToken || apiToken.length < MIN_API_TOKEN_LENGTH) {
      throw new Error("SONORA_API_TOKEN (at least 32 characters) is required when binding beyond loopback");
    }
    if (!certFile || !keyFile) {
      throw new Error("SONORA_TLS_CERT_FILE and SONORA_TLS_KEY_FILE are required when binding beyond loopback");
    }
    tlsOptions = { cert: readFileSync(certFile), key: readFileSync(keyFile) };
  }

  const server = createServer({ apiToken, tlsOptions });
  server.listen(port, host, () => {
    process.stdout.write(`Sonora API listening on ${tlsOptions ? "https" : "http"}://${host}:${port}\\n`);
  });
  return server;
}

if (import.meta.url === `file://${process.argv[1]}`) startServer();
