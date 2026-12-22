import assert from "node:assert/strict";
import test from "node:test";
import { buildApp } from "../dist/app.js";

test("health endpoint reports API process health", async (t) => {
  const app = await buildApp();
  t.after(() => app.close());

  const response = await app.inject({
    method: "GET",
    url: "/api/v1/health",
  });

  assert.equal(response.statusCode, 200);
  assert.deepEqual(response.json(), {
    status: "ok",
    service: "sonora-api",
    apiVersion: "v1",
  });
});

test("unknown routes use the documented error envelope", async (t) => {
  const app = await buildApp();
  t.after(() => app.close());

  const response = await app.inject({
    method: "GET",
    url: "/api/v1/not-implemented",
  });

  assert.equal(response.statusCode, 404);
  const body = response.json();
  assert.equal(body.error.code, "NOT_FOUND");
  assert.equal(body.error.message, "The requested API route does not exist");
  assert.equal(typeof body.error.requestId, "string");
});

test("browser CORS is limited to the configured web origin", async (t) => {
  const app = await buildApp({ webOrigin: "https://web.sonora.test" });
  t.after(() => app.close());

  const allowed = await app.inject({
    method: "OPTIONS",
    url: "/api/v1/health",
    headers: {
      origin: "https://web.sonora.test",
      "access-control-request-method": "GET",
    },
  });
  assert.equal(allowed.headers["access-control-allow-origin"], "https://web.sonora.test");

  const denied = await app.inject({
    method: "OPTIONS",
    url: "/api/v1/health",
    headers: {
      origin: "https://untrusted.example",
      "access-control-request-method": "GET",
    },
  });
  assert.notEqual(denied.headers["access-control-allow-origin"], "https://untrusted.example");
});

 
import { createDatabasePool } from "../dist/database.js";

test("database operations require an explicit connection string", () => {
  assert.throws(
    () => createDatabasePool({ connectionString: "" }),
    /DATABASE_URL is required/,
  );
});
