import { useEffect, useState } from "react";

type Health = {
  status: string;
  service: string;
  apiVersion: string;
};

const apiBase = import.meta.env.VITE_SONORA_API_URL ?? "http://localhost:3000";

export default function App() {
  const [health, setHealth] = useState<Health | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const controller = new AbortController();

    fetch(`${apiBase}/api/v1/health`, { signal: controller.signal })
      .then(async (response) => {
        if (!response.ok) throw new Error(`API returned HTTP ${response.status}`);
        return (await response.json()) as Health;
      })
      .then(setHealth)
      .catch((reason: unknown) => {
        if (reason instanceof DOMException && reason.name === "AbortError") return;
        setError(reason instanceof Error ? reason.message : "Unable to reach Sonora API");
      });

    return () => controller.abort();
  }, []);

  return (
    <main>
      <h1>Sonora</h1>
      <p>Web companion foundation</p>
      <section aria-live="polite">
        {health ? (
          <p>API connected · {health.service} · {health.apiVersion}</p>
        ) : error ? (
          <p>API unavailable · {error}</p>
        ) : (
          <p>Connecting to Sonora API…</p>
        )}
      </section>
    </main>
  );
}
