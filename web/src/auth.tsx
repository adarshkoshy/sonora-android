import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from "react";
import { createSonoraApi, type SonoraDevice, type SonoraUser } from "./api";

type SonoraAuthContextValue = {
  api: ReturnType<typeof createSonoraApi>;
  user: SonoraUser | null;
  devices: SonoraDevice[];
  loading: boolean;
  error: string | null;
  login(email: string, password: string): Promise<void>;
  register(email: string, password: string, displayName?: string): Promise<void>;
  refreshAccount(): Promise<void>;
  refreshDevices(): Promise<void>;
  registerDevice(name: string): Promise<void>;
  revokeDevice(id: string): Promise<void>;
  logout(): Promise<void>;
};

const SonoraAuthContext = createContext<SonoraAuthContextValue | null>(null);

/** State bridge for account/settings screens; it intentionally renders no UI. */
export function SonoraAuthProvider({ children }: { children: ReactNode }) {
  const api = useMemo(() => createSonoraApi(), []);
  const [user, setUser] = useState<SonoraUser | null>(null);
  const [devices, setDevices] = useState<SonoraDevice[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const run = useCallback(async (action: () => Promise<void>) => {
    setLoading(true);
    setError(null);
    try { await action(); }
    catch (reason) {
      const message = reason instanceof Error ? reason.message : "Sonora account request failed";
      setError(message);
      throw reason;
    } finally { setLoading(false); }
  }, []);

  const login = useCallback((email: string, password: string) => run(async () => {
    setUser(await api.login({ email, password }));
  }), [api, run]);

  const register = useCallback((email: string, password: string, displayName?: string) => run(async () => {
    setUser(await api.register({ email, password, displayName }));
  }), [api, run]);

  const refreshAccount = useCallback(() => run(async () => {
    setUser((await api.me()).user);
  }), [api, run]);

  const refreshDevices = useCallback(() => run(async () => {
    setDevices((await api.devices()).devices);
  }), [api, run]);

  const registerDevice = useCallback((name: string) => run(async () => {
    await api.registerDevice({ name, platform: "web" });
    setDevices((await api.devices()).devices);
  }), [api, run]);

  const revokeDevice = useCallback((id: string) => run(async () => {
    await api.revokeDevice(id);
    setDevices((await api.devices()).devices);
  }), [api, run]);

  const logout = useCallback(() => run(async () => {
    await api.logout();
    setUser(null);
    setDevices([]);
  }), [api, run]);

  const value = useMemo(() => ({
    api, user, devices, loading, error, login, register, refreshAccount,
    refreshDevices, registerDevice, revokeDevice, logout,
  }), [api, user, devices, loading, error, login, register, refreshAccount, refreshDevices, registerDevice, revokeDevice, logout]);

  return <SonoraAuthContext.Provider value={value}>{children}</SonoraAuthContext.Provider>;
}

export function useSonoraAuth() {
  const value = useContext(SonoraAuthContext);
  if (!value) throw new Error("useSonoraAuth must be used within SonoraAuthProvider");
  return value;
}
