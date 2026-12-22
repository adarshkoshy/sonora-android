import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import test from "node:test";
import { buildApp } from "../dist/app.js";

function memoryRepository() {
  const users = new Map();
  const sessions = new Map();
  const devices = new Map();

  return {
    async createUser(email, displayName, passwordHash) {
      if (users.has(email)) return null;
      const user = { id: randomUUID(), email, displayName, passwordHash };
      users.set(email, user);
      return { id: user.id, email, displayName };
    },
    async findUserByEmail(email) {
      const user = users.get(email);
      return user ? { ...user } : null;
    },
    async createSession(userId, tokenHash, expiresAt) {
      sessions.set(tokenHash, { userId, expiresAt, revoked: false });
    },
    async findActiveSession(tokenHash) {
      const session = sessions.get(tokenHash);
      if (!session || session.revoked || session.expiresAt <= new Date()) return null;
      const user = [...users.values()].find((entry) => entry.id === session.userId);
      return user ? { id: user.id, email: user.email, displayName: user.displayName } : null;
    },
    async revokeSession(tokenHash) {
      const session = sessions.get(tokenHash);
      if (session) session.revoked = true;
    },
    async listDevices(userId) {
      return [...devices.values()].filter((device) => device.userId === userId && !device.revoked)
        .map(({ userId: _userId, revoked: _revoked, ...device }) => device);
    },
    async createDevice(userId, name, platform) {
      const device = {
        id: randomUUID(), userId, name, platform,
        createdAt: new Date().toISOString(), lastSeenAt: new Date().toISOString(), revoked: false,
      };
      devices.set(device.id, device);
      const { userId: _userId, revoked: _revoked, ...publicDevice } = device;
      return publicDevice;
    },
    async revokeDevice(userId, deviceId) {
      const device = devices.get(deviceId);
      if (!device || device.userId !== userId || device.revoked) return false;
      device.revoked = true;
      return true;
    },
  };
}

test("registration creates a session without returning password material", async (t) => {
  const app = await buildApp({ authRepository: memoryRepository() });
  t.after(() => app.close());

  const response = await app.inject({
    method: "POST",
    url: "/api/v1/auth/register",
    payload: { email: "  listener@example.com ", password: "a-long-test-password", displayName: "Listener" },
  });
  assert.equal(response.statusCode, 201);
  const body = response.json();
  assert.equal(body.user.email, "listener@example.com");
  assert.equal(body.tokenType, "Bearer");
  assert.equal(typeof body.accessToken, "string");
  assert.equal("passwordHash" in body.user, false);
  assert.equal("password" in body.user, false);
});

test("login rejects incorrect credentials and accepts the correct password", async (t) => {
  const app = await buildApp({ authRepository: memoryRepository() });
  t.after(() => app.close());

  await app.inject({
    method: "POST", url: "/api/v1/auth/register",
    payload: { email: "login@example.com", password: "correct-horse-battery" },
  });
  const rejected = await app.inject({
    method: "POST", url: "/api/v1/auth/login",
    payload: { email: "login@example.com", password: "wrong-password" },
  });
  assert.equal(rejected.statusCode, 401);

  const accepted = await app.inject({
    method: "POST", url: "/api/v1/auth/login",
    payload: { email: "login@example.com", password: "correct-horse-battery" },
  });
  assert.equal(accepted.statusCode, 200);
  assert.equal(typeof accepted.json().accessToken, "string");
});

test("authenticated device registration is scoped to the signed-in user", async (t) => {
  const app = await buildApp({ authRepository: memoryRepository() });
  t.after(() => app.close());

  const registered = await app.inject({
    method: "POST", url: "/api/v1/auth/register",
    payload: { email: "device@example.com", password: "another-long-password" },
  });
  const token = registered.json().accessToken;

  const unauthorized = await app.inject({ method: "GET", url: "/api/v1/devices" });
  assert.equal(unauthorized.statusCode, 401);

  const created = await app.inject({
    method: "POST", url: "/api/v1/devices",
    headers: { authorization: `Bearer ${token}` },
    payload: { name: "My Android", platform: "android" },
  });
  assert.equal(created.statusCode, 201);
  const deviceId = created.json().device.id;

  const listed = await app.inject({
    method: "GET", url: "/api/v1/devices",
    headers: { authorization: `Bearer ${token}` },
  });
  assert.equal(listed.json().devices.length, 1);

  const revoked = await app.inject({
    method: "DELETE", url: `/api/v1/devices/${deviceId}`,
    headers: { authorization: `Bearer ${token}` },
  });
  assert.equal(revoked.statusCode, 204);

  const afterRevoke = await app.inject({
    method: "GET", url: "/api/v1/devices",
    headers: { authorization: `Bearer ${token}` },
  });
  assert.equal(afterRevoke.json().devices.length, 0);
});

test("logout revokes the current bearer session", async (t) => {
  const app = await buildApp({ authRepository: memoryRepository() });
  t.after(() => app.close());

  const registered = await app.inject({
    method: "POST", url: "/api/v1/auth/register",
    payload: { email: "logout@example.com", password: "a-different-long-password" },
  });
  const token = registered.json().accessToken;
  const headers = { authorization: `Bearer ${token}` };

  assert.equal((await app.inject({ method: "GET", url: "/api/v1/auth/me", headers })).statusCode, 200);
  assert.equal((await app.inject({ method: "POST", url: "/api/v1/auth/logout", headers })).statusCode, 204);
  assert.equal((await app.inject({ method: "GET", url: "/api/v1/auth/me", headers })).statusCode, 401);
});
