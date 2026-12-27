export type SonoraUser = { id: string; email: string; displayName: string | null };
export type SonoraDevice = { id: string; name: string; platform: "android" | "web" | "desktop"; createdAt: string; lastSeenAt: string | null };
export type SonoraSession = { user: SonoraUser; accessToken: string; tokenType: "Bearer"; expiresIn: number };
type ErrorBody = { error?: { code?: string; message?: string } };

export class SonoraApiError extends Error {
  constructor(public readonly status: number, public readonly code: string, message: string) {
    super(message);
    this.name = "SonoraApiError";
  }
}

/** Keeps the 30-day token in memory; reload signs out instead of persisting it in browser storage. */
export function createSonoraApi(baseUrl = import.meta.env.VITE_SONORA_API_URL ?? "http://localhost:3000", fetcher: typeof fetch = fetch) {
  let accessToken: string | null = null;

  async function request<T>(path: string, init: RequestInit = {}, authenticated = true): Promise<T> {
    const headers = new Headers(init.headers);
    headers.set("Accept", "application/json");
    if (init.body) headers.set("Content-Type", "application/json");
    if (authenticated && accessToken) headers.set("Authorization", `Bearer ${accessToken}`);
    const response = await fetcher(`${baseUrl.replace(/\/$/, "")}/api/v1${path}`, { ...init, headers });
    if (!response.ok) {
      const body = (await response.json().catch(() => ({}))) as ErrorBody;
      throw new SonoraApiError(response.status, body.error?.code ?? "API_ERROR", body.error?.message ?? `Sonora API returned HTTP ${response.status}`);
    }
    if (response.status === 204) return undefined as T;
    return (await response.json()) as T;
  }

  return {
    get isAuthenticated() { return accessToken !== null; },
    clearSession() { accessToken = null; },
    async register(input: { email: string; password: string; displayName?: string }) {
      const session = await request<SonoraSession>("/auth/register", { method: "POST", body: JSON.stringify(input) }, false);
      accessToken = session.accessToken;
      return session.user;
    },
    async login(input: { email: string; password: string }) {
      const session = await request<SonoraSession>("/auth/login", { method: "POST", body: JSON.stringify(input) }, false);
      accessToken = session.accessToken;
      return session.user;
    },
    me() { return request<{ user: SonoraUser }>("/auth/me"); },
    async logout() { try { await request<void>("/auth/logout", { method: "POST" }); } finally { accessToken = null; } },
    devices() { return request<{ devices: SonoraDevice[] }>("/devices"); },
    registerDevice(input: { name: string; platform: SonoraDevice["platform"] }) {
      return request<{ device: SonoraDevice }>("/devices", { method: "POST", body: JSON.stringify(input) });
    },
    revokeDevice(id: string) { return request<void>(`/devices/${encodeURIComponent(id)}`, { method: "DELETE" }); },
  };
}
