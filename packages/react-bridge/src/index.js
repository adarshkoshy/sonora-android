import { useCallback, useEffect, useState } from "react";

function normalizeEndpoint(baseUrl, apiToken) {
  const parsed = new URL(baseUrl);
  const localHosts = new Set(["localhost", "127.0.0.1", "::1"]);
  if (parsed.username || parsed.password || parsed.search || parsed.hash) {
    throw new TypeError("API base URL must not contain credentials, query parameters, or a fragment");
  }
  if (parsed.protocol !== "https:" && !(parsed.protocol === "http:" && localHosts.has(parsed.hostname))) {
    throw new TypeError("Non-local API endpoints must use HTTPS");
  }
  if (!localHosts.has(parsed.hostname) && (!apiToken || apiToken.length < 32)) {
    throw new TypeError("A bearer token of at least 32 characters is required for remote API endpoints");
  }
  return parsed.toString().replace(/\/$/, "");
}

export function createSonoraClient({
  baseUrl = "http://127.0.0.1:4317",
  apiToken = null,
  fetchImpl = fetch
} = {}) {
  const base = normalizeEndpoint(baseUrl, apiToken);
  const headers = apiToken ? { authorization: `Bearer ${apiToken}` } : {};
  return Object.freeze({
    async getProviders({ signal } = {}) {
      const response = await fetchImpl(`${base}/v1/providers`, { headers, signal });
      if (!response.ok) throw new Error(`Provider catalog request failed (${response.status})`);
      return (await response.json()).providers;
    },
    async resolveDownload(preference, { signal } = {}) {
      const response = await fetchImpl(`${base}/v1/download/resolve`, {
        method: "POST",
        headers: { ...headers, "content-type": "application/json" },
        body: JSON.stringify({ preference }),
        signal
      });
      const payload = await response.json();
      if (!response.ok) throw new Error(payload.error ?? `Download resolution failed (${response.status})`);
      return payload.selection;
    }
  });
}

export function useSonoraProviders(client) {
  const [providers, setProviders] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  useEffect(() => {
    const controller = new AbortController();
    client.getProviders({ signal: controller.signal })
      .then(value => setProviders(value))
      .catch(reason => { if (reason.name !== "AbortError") setError(reason); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [client]);

  const resolveDownload = useCallback((preference, options) =>
    client.resolveDownload(preference, options), [client]);

  return { providers, loading, error, resolveDownload };
}
