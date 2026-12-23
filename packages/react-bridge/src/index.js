import { useCallback, useEffect, useState } from "react";

export function createSonoraClient({ baseUrl = "http://127.0.0.1:4317", fetchImpl = fetch } = {}) {
  const base = baseUrl.replace(/\/$/, "");
  return Object.freeze({
    async getProviders({ signal } = {}) {
      const response = await fetchImpl(`${base}/v1/providers`, { signal });
      if (!response.ok) throw new Error(`Provider catalog request failed (${response.status})`);
      return (await response.json()).providers;
    },
    async resolveDownload(preference, { signal } = {}) {
      const response = await fetchImpl(`${base}/v1/download/resolve`, {
        method: "POST",
        headers: { "content-type": "application/json" },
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
