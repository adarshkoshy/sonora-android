export const DOWNLOAD_PROVIDER_TYPE = "download_provider";
export const QUALITY_KINDS = Object.freeze(["", "lossless", "lossy", "spatial"]);
export const MAX_PROVIDER_COUNT = 64;
export const MAX_OPTIONS_PER_PROVIDER = 64;

export function validateProvider(provider) {
  if (!provider || typeof provider !== "object" || Array.isArray(provider)) {
    throw new TypeError("Provider must be an object");
  }
  for (const field of ["id", "name"]) {
    if (typeof provider[field] !== "string" || !provider[field].trim() || provider[field].length > 256) {
      throw new TypeError(`Provider ${field} is invalid`);
    }
  }
  if (provider.priority !== undefined && (!Number.isFinite(provider.priority) || Math.abs(provider.priority) > 1_000_000)) {
    throw new TypeError("Provider priority is invalid");
  }
  if (!Array.isArray(provider.qualityOptions) || provider.qualityOptions.length > MAX_OPTIONS_PER_PROVIDER) {
    throw new TypeError("Provider qualityOptions must be a bounded array");
  }
  const ids = new Set();
  for (const option of provider.qualityOptions) {
    if (!option || typeof option !== "object" || Array.isArray(option) ||
        typeof option.id !== "string" || !option.id.trim() || option.id.length > 256 ||
        typeof option.label !== "string" || !option.label.trim() || option.label.length > 256 ||
        typeof option.kind !== "string" || !QUALITY_KINDS.includes(option.kind.toLowerCase()) ||
        (option.description !== undefined && (typeof option.description !== "string" || option.description.length > 1024))) {
      throw new TypeError("Provider contains an invalid advertised quality option");
    }
    const key = option.id.toLowerCase();
    if (ids.has(key)) throw new TypeError("Provider contains duplicate quality option IDs");
    ids.add(key);
  }
  return provider;
}

export function resolveDownloadSelection(providers, preference) {
  if (!Array.isArray(providers) || providers.length > MAX_PROVIDER_COUNT) {
    throw new TypeError("Provider list is invalid or too large");
  }
  if (!preference || typeof preference.qualityId !== "string" || !preference.qualityId.trim()) {
    throw new TypeError("A qualityId preference is required");
  }

  const ordered = providers.map(validateProvider).slice().sort((a, b) =>
    (Number.isFinite(a.priority) ? a.priority : 0) - (Number.isFinite(b.priority) ? b.priority : 0));
  const preferred = ordered.find(p => p.id === preference.providerId);
  const requestedId = preference.qualityId.toLowerCase();
  const requested = preferred?.qualityOptions.find(o => o.id.toLowerCase() === requestedId)
    ?? ordered.flatMap(p => p.qualityOptions).find(o => o.id.toLowerCase() === requestedId);
  const requestedKind = requested?.kind.toLowerCase();
  const attempts = [];
  const add = (provider, option) => {
    if (provider && option && !attempts.some(a => a.provider.id === provider.id &&
        a.option.id.toLowerCase() === option.id.toLowerCase())) attempts.push({ provider, option });
  };

  // Preserve the user's requested source when it advertises the exact option.
  add(preferred, preferred?.qualityOptions.find(o => o.id.toLowerCase() === requestedId));
  // Otherwise prefer the same advertised option from the next eligible source.
  for (const provider of ordered) {
    if (provider.id === preferred?.id) continue;
    add(provider, provider.qualityOptions.find(o => o.id.toLowerCase() === requestedId));
  }
  // If the option exists elsewhere, retain its audio type while changing source.
  if (requestedKind) {
    for (const provider of ordered) {
      if (provider.id === preferred?.id) continue;
      add(provider, provider.qualityOptions.find(o => o.kind.toLowerCase() === requestedKind));
    }
    add(preferred, preferred?.qualityOptions.find(o => o.kind.toLowerCase() === requestedKind));
  }
  // If the requested ID/type is unknown or unavailable everywhere, use the
  // preferred source's first advertised option before moving through fallbacks.
  add(preferred, preferred?.qualityOptions[0]);
  for (const provider of ordered) {
    if (provider.id === preferred?.id) continue;
    add(provider, provider.qualityOptions[0]);
  }

  if (!attempts.length) return null;
  const { provider, option } = attempts[0];
  const usedFallback = provider.id !== preference.providerId || option.id.toLowerCase() !== requestedId;
  return Object.freeze({
    providerId: provider.id,
    providerName: provider.name,
    qualityId: option.id,
    qualityLabel: option.label,
    qualityKind: option.kind,
    usedFallback,
    fallbackReason: usedFallback
      ? "The requested source or audio type was unavailable; selected the next eligible advertised option."
      : null
  });
}
