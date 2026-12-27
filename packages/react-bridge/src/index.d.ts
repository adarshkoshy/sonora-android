import type { ProviderDescriptor, DownloadPreference, ResolvedDownloadSelection } from "@sonora/contracts";

export interface SonoraClient {
  getProviders(options?: { signal?: AbortSignal }): Promise<ProviderDescriptor[]>;
  resolveDownload(
    preference: DownloadPreference,
    options?: { signal?: AbortSignal }
  ): Promise<ResolvedDownloadSelection>;
}
export declare function createSonoraClient(options?: {
  baseUrl?: string;
  apiToken?: string;
  fetchImpl?: typeof fetch;
}): SonoraClient;
export declare function useSonoraProviders(client: SonoraClient): {
  providers: ProviderDescriptor[];
  loading: boolean;
  error: Error | null;
  resolveDownload(preference: DownloadPreference, options?: { signal?: AbortSignal }): Promise<ResolvedDownloadSelection>;
};
