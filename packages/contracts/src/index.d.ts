export type QualityKind = "" | "lossless" | "lossy" | "spatial";
export interface QualityOption {
  id: string;
  label: string;
  kind: QualityKind;
  description?: string;
}
export interface ProviderDescriptor {
  id: string;
  name: string;
  priority?: number;
  qualityOptions: QualityOption[];
}
export interface DownloadPreference {
  providerId?: string;
  qualityId: string;
}
export interface ResolvedDownloadSelection {
  providerId: string;
  providerName: string;
  qualityId: string;
  qualityLabel: string;
  qualityKind: QualityKind;
  usedFallback: boolean;
  fallbackReason: string | null;
}
export declare function validateProvider(provider: ProviderDescriptor): ProviderDescriptor;
export declare function resolveDownloadSelection(
  providers: ProviderDescriptor[],
  preference: DownloadPreference
): ResolvedDownloadSelection | null;
