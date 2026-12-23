import test from "node:test";
import assert from "node:assert/strict";
import { createServer } from "../src/server.js";
import { validateProvider } from "@sonora/contracts";

const providers = [
  { id: "primary", name: "Primary", priority: 0, qualityOptions: [{ id: "flac", label: "FLAC · Lossless", kind: "lossless" }] },
  { id: "backup", name: "Backup", priority: 1, qualityOptions: [{ id: "aac", label: "AAC · High quality", kind: "lossy" }] }
];
const apiToken = "sonora-test-token-with-more-than-32-characters";

async function withServer(options, run) {
  const server = createServer(options);
  await new Promise(resolve => server.listen(0, "127.0.0.1", resolve));
  const address = server.address();
  try { await run(`http://127.0.0.1:${address.port}`); }
  finally { await new Promise((resolve, reject) => server.close(error => error ? reject(error) : resolve())); }
}

test("health endpoint reports service status", async () => {
  await withServer({}, async base => {
    const response = await fetch(`${base}/health`);
    assert.equal(response.status, 200);
    assert.deepEqual(await response.json(), { status: "ok", service: "sonora-api" });
  });
});

test("provider catalog returns only configured manifest metadata", async () => {
  await withServer({ providers }, async base => {
    const response = await fetch(`${base}/v1/providers`);
    assert.deepEqual((await response.json()).providers, providers);
  });
});

test("protected endpoints reject missing and invalid bearer tokens", async () => {
  await withServer({ providers, apiToken }, async base => {
    const missing = await fetch(`${base}/v1/providers`);
    assert.equal(missing.status, 401);
    const invalid = await fetch(`${base}/v1/providers`, {
      headers: { authorization: "Bearer " + "x".repeat(apiToken.length) }
    });
    assert.equal(invalid.status, 401);
    const valid = await fetch(`${base}/v1/providers`, {
      headers: { authorization: `Bearer ${apiToken}` }
    });
    assert.equal(valid.status, 200);
    assert.deepEqual((await valid.json()).providers, providers);
    const health = await fetch(`${base}/health`);
    assert.equal(health.status, 200);
  });
});

test("server rejects weak API tokens", () => {
  assert.throws(() => createServer({ apiToken: "short" }), /at least 32 characters/i);
});

test("resolver selects the requested advertised option", async () => {
  await withServer({ providers }, async base => {
    const response = await fetch(`${base}/v1/download/resolve`, {
      method: "POST", headers: { "content-type": "application/json" },
      body: JSON.stringify({ preference: { providerId: "primary", qualityId: "flac" } })
    });
    const body = await response.json();
    assert.equal(response.status, 200);
    assert.equal(body.selection.qualityLabel, "FLAC · Lossless");
    assert.equal(body.selection.usedFallback, false);
  });
});

test("resolver reports fallback when the selected source is unavailable", async () => {
  await withServer({ providers }, async base => {
    const response = await fetch(`${base}/v1/download/resolve`, {
      method: "POST", headers: { "content-type": "application/json" },
      body: JSON.stringify({ preference: { providerId: "primary", qualityId: "aac" } })
    });
    const body = await response.json();
    assert.equal(response.status, 200);
    assert.equal(body.selection.providerId, "backup");
    assert.equal(body.selection.usedFallback, true);
  });
});

test("unknown quality IDs fall back to the preferred provider's first advertised option", async () => {
  await withServer({ providers }, async base => {
    const response = await fetch(`${base}/v1/download/resolve`, {
      method: "POST", headers: { "content-type": "application/json" },
      body: JSON.stringify({ preference: { providerId: "primary", qualityId: "not-advertised" } })
    });
    const body = await response.json();
    assert.equal(response.status, 200);
    assert.equal(body.selection.providerId, "primary");
    assert.equal(body.selection.qualityId, "flac");
    assert.equal(body.selection.usedFallback, true);
  });
});

test("provider quality metadata has bounded labels and descriptions", () => {
  assert.throws(() => validateProvider({
    id: "oversized", name: "Oversized",
    qualityOptions: [{ id: "flac", label: "x".repeat(257), kind: "lossless" }]
  }), /invalid advertised quality option/i);
  assert.throws(() => validateProvider({
    id: "oversized", name: "Oversized",
    qualityOptions: [{ id: "flac", label: "FLAC", kind: "lossless", description: "x".repeat(1025) }]
  }), /invalid advertised quality option/i);
});

test("oversized resolver bodies are rejected", async () => {
  await withServer({ providers }, async base => {
    const response = await fetch(`${base}/v1/download/resolve`, {
      method: "POST", body: " ".repeat(70 * 1024)
    });
    assert.equal(response.status, 413);
  });
});

test("browser preflight is allowed only for configured local development origins", async () => {
  await withServer({}, async base => {
    const allowed = await fetch(`${base}/v1/providers`, { method: "OPTIONS", headers: { origin: "http://localhost:5173" } });
    assert.equal(allowed.status, 204);
    assert.equal(allowed.headers.get("access-control-allow-origin"), "http://localhost:5173");
    const denied = await fetch(`${base}/v1/providers`, { method: "OPTIONS", headers: { origin: "https://untrusted.example" } });
    assert.equal(denied.status, 403);
  });
});
