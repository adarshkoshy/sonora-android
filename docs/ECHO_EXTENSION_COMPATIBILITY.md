# Echo extension compatibility feasibility

**Status:** research and architecture proposal; no Echo extension execution or online playback is implemented by this document.

## Executive summary

Echo is a meaningful second extension ecosystem for Sonora because its Android implementation defines music extensions with catalogue/search clients and a track-streaming client. The older Echo Android host discovers extension APKs, reads Android package metadata, and dynamically loads extension classes. Its common extension contract models HTTP requests, stream variants, HLS/DASH, request headers, and byte-stream providers.

The repository's `main` README says development focus has shifted to a Compose Multiplatform remake and points users to the `compose` branch. Inspection of that branch's current source tree shows a new multiplatform client/playback UI, but no equivalent extension API/runtime tree. Therefore, the concrete compatibility target must be versioned explicitly: the legacy Android Echo extension ABI is not automatically the same as any future multiplatform ABI.

**Recommendation:** build an Echo compatibility adapter behind Sonora's extension capability boundary. Do not directly reuse Echo's APK loader in Sonora's main process, and do not claim generic Echo APK compatibility until an isolated-runtime proof of concept passes.

## Upstream findings

Repositories inspected:

- Echo: https://github.com/brahmkshatriya/echo
- Legacy Android extension contract: `main` branch, `common/src/commonMain/kotlin/dev/brahmkshatriya/echo/common`
- Current multiplatform rewrite: `compose` branch

### Legacy music extension contract

The legacy common API separates the extension into capability clients. The music extension can expose:

- A base extension client and optional login client.
- Home, search/quick-search and library feeds.
- Track, album, artist and playlist clients.
- A `TrackClient` with `loadTrack(track, isDownload)`, `loadStreamableMedia(streamable, isDownload)`, and optional track feed loading.
- Lyrics and tracking capabilities as separate extension clients.

The stream model is richer than a plain URL. A loaded server media can contain multiple sources, optionally merged. HTTP sources carry a `NetworkRequest` (URL, headers, HTTP method and optional body), source type (progressive, HLS or DASH), quality/title and live flag. Raw sources expose a position-aware input provider with a declared byte length. Widevine decryption is represented in the model too.

This means a safe adapter needs to preserve source selection, headers, media type, seek/range behavior and stream lifetime. It must not flatten every result to a bare URL.

### Legacy installation and execution model

The legacy host discovers APKs from installed packages and a local extensions directory. It reads package metadata and required feature declarations, then uses a `DexClassLoader` to instantiate extension classes. The loader also extracts native libraries from the APK.

That is dynamic code execution in the host application process, not a sandbox. A third-party extension could execute with the host app's effective process privileges. Sonora must not silently adopt this trust model.

### Current multiplatform branch

The current `compose` branch is a multiplatform rewrite. Its inspected tree contains Android, desktop, iOS and web app targets and a shared client/playback UI. The current tree does not expose the legacy `common/.../Extension.kt`, `MusicExtensionsProvider`, or legacy extension APK loader paths. Treat this as a distinct upstream generation until the Echo maintainers publish a stable plugin ABI for it.

## Sonora integration proposal

### 1. Normalize Echo media into Sonora provider models

Create an internal provider boundary that maps:

- Echo media identity and metadata -> Sonora remote track/album/artist/playlist DTOs.
- Search/feed pages -> Sonora paged catalogue results.
- Echo streamables -> Sonora stream candidates, preserving quality and source type.
- Echo HTTP request headers -> per-item playback request headers, never global player headers.
- Echo raw input providers -> a bounded streaming bridge only if seek and length semantics can be honored.
- Extension login state -> a dedicated per-extension credential vault, separate from Sonora account credentials.

The adapter should declare supported capabilities per extension. Unsupported operations return an explicit unsupported result rather than silently failing or pretending to work.

### 2. Playback path

The preferred playback path is:

1. Sonora asks the adapter to load the selected Echo track.
2. The adapter returns typed stream candidates.
3. Sonora validates the source scheme, host policy, request headers, content type and stream type.
4. Media3 receives a per-item data source with the extension's required headers and range/seek behavior.
5. Errors, expired links and token refresh are surfaced through a bounded adapter call; credentials and sensitive headers are never logged.

Progressive and HLS sources are the first useful targets. DASH can follow after Media3 compatibility tests. Raw sources require a separate seekable bridge and should not be advertised until range/position behavior is proven. Widevine/decryption is out of initial scope and must not be implemented by bypassing DRM or provider restrictions.

### 3. Runtime and trust boundary

**Do not load third-party DEX into Sonora's main process.**

Preferred investigation order:

- Ask Echo maintainers whether a stable, documented IPC/service API or a multiplatform extension ABI is planned.
- Prototype an isolated extension worker with a narrow, versioned IPC contract and explicit host-brokered capabilities.
- If an isolated worker cannot safely load the legacy APK under Android platform constraints, support only extensions that explicitly implement a Sonora/Echo bridge contract, or build a reviewed first-party adapter for a specific provider.
- Keep the extension runtime disabled until package signature/hash, ABI version, declared capabilities, network destination policy, request quotas, timeouts, cancellation and crash recovery are enforced.

An isolated process alone is not a complete security guarantee. Validate Android UID/permission behavior, file access, native library loading, network access and IPC authorization in a device proof of concept before relying on it.

### 4. Permissions

Initial grantable capabilities:

- `catalog.search`
- `catalog.browse`
- `playback.resolve`
- `network.request` with explicit HTTPS host allowlist and per-request limits
- `account.secret.read` only through a scoped credential broker, never raw vault access

Default-deny capabilities:

- Arbitrary filesystem/storage access
- Contacts, location, microphone or unrelated device APIs
- Arbitrary cleartext HTTP
- Unrestricted background execution
- Arbitrary intents, package installation or shell execution
- DRM bypass, paywall circumvention or access-control circumvention

A user must review the extension identity, publisher, requested hosts and capabilities before enabling it. Revocation must immediately invalidate brokered credentials and active sessions.

### 5. Repository and package handling

The legacy Echo host supports installed extension APKs and APKs stored in its own extension directory. Do not assume its repository index format is the same as Mornye's `registry.json` format. Treat Echo repository ingestion as a separate adapter:

- Fetch only explicit HTTPS repository endpoints.
- Parse a versioned index schema with strict size and field limits.
- Validate package identity, extension ID, version, ABI and publisher/signing identity.
- Verify a pinned SHA-256 digest before installation or execution.
- Reject path traversal, nested archive bombs, unexpected native libraries and unbounded downloads.
- Show source repository and publisher provenance in the UI.

A valid checksum proves file integrity against the supplied index; it does not prove that the publisher or extension is trustworthy.

## Licensing and upstream etiquette

Echo's repository uses the Unabandon Public License (UPL). Its license text incorporates GPLv3 and adds a public-source requirement for derivative works. Before linking, bundling, modifying or distributing Echo code or libraries, obtain a legal review of the exact dependency and distribution model. This proposal is a clean-room description of behavior and API mapping; it does not copy Echo implementation source into Sonora.

Echo's `AI_POLICY.md` asks contributors to disclose AI usage in PRs/issues and to test contributions before submission. Any upstream contribution should follow that policy and be reviewed by maintainers. This Sonora work should not be submitted upstream without an explicit decision and human review.

## Phased implementation plan

| Phase | Deliverable | Exit criteria |
| --- | --- | --- |
| 0 | Compatibility contract and legal/security review | Exact legacy ABI/version pinned; upstream direction clarified |
| 1 | Pure Kotlin DTOs and mapping tests | Search/metadata/stream candidates map without loading third-party code |
| 2 | Runtime feasibility spike | Device proof of process isolation, package access, IPC, native libs and crash containment |
| 3 | First provider adapter | One permissively usable/test provider can search, resolve and play authorized audio |
| 4 | Media3 streaming integration | Headers, redirects, range requests, HLS, cancellation and token expiry tested |
| 5 | User-facing extension manager | Source provenance, capability review, enable/disable/update/revoke and diagnostics |

## Acceptance tests for the first playable adapter

- Search results and track metadata map to Sonora without losing provider identity.
- Multiple stream qualities remain selectable.
- Per-request headers are applied only to the relevant stream.
- HTTPS host policy is enforced after redirects as well as before the request.
- Seeking works for progressive media with byte-range support.
- HLS playback works without leaking authorization headers to unrelated hosts.
- Expired URLs can be refreshed without exposing credentials in logs.
- A hung or crashing extension cannot freeze or crash the player process.
- Revoking an extension stops its active requests and invalidates its credential grants.
- No extension can access arbitrary local files or silently fetch remote playlist entries.

## Current state

This is a feasibility and design document only. Sonora does **not** yet load Echo extensions, execute third-party extension code, or provide Echo-powered online playback. Mornye compatibility remains a separate ecosystem adapter; shared permission and playback boundaries should be reused, but repository formats and plugin ABIs must remain distinct.


## Working Android fork target: echo-nightly

The concrete compatibility reference is now the working Android fork:

- Repository: https://github.com/itsmechinmoy/echo-nightly
- Default branch: `main`
- Inspected commit: `f210820680cd5e7bdcb383e3daab3fa2c06b71e0`
- Parent repository: https://github.com/brahmkshatriya/echo

The inspected fork retains the legacy Android extension API and implementation paths, including:

- `common` module with `MusicExtension`, `Track`, `Streamable`, `NetworkRequest` and provider/client contracts.
- Android extension discovery and package parsing in `ExtensionParser`.
- APK class loading through `DexLoader` / `DexClassLoader`.
- Media3 integration through `StreamableResolver`, `StreamableDataSource` and raw stream handling.

This is a more useful target than assuming the newer Compose Multiplatform rewrite has the same ABI. Sonora's adapter work is pinned to the inspected legacy Android contract for now; it is not a promise of compatibility with future Echo ABIs.

### Sonora implementation status

The first clean-room adapter foundation now exists under `android/app/src/main/java/org/sonora/android/echo`:

- Provider-namespaced remote track identity, kept separate from local MediaStore `AudioTrack` IDs.
- Typed progressive, HLS and DASH source kinds.
- HTTP request metadata preserving URL, method, body and per-candidate headers.
- A Media3 source factory for progressive, HLS and DASH items, with per-candidate request headers and bounded connection/read timeouts.
- OkHttp redirects disabled; each Media3 data request is checked against the candidate's original host before candidate-scoped headers are applied.
- Validation for HTTPS, exact approved host, default HTTPS port, URL user-info/fragments, bounded headers/body and header injection.
- Unit tests for source metadata, request bodies and rejected inputs.

Raw Echo byte-stream providers are deliberately not mapped yet because their suspendable position/length contract needs a dedicated seekable Media3 bridge. Cross-host redirects and manifest references are refused rather than followed with provider credentials; multi-host CDN manifests therefore need an explicit per-host credential policy before they can be supported.

### Runtime boundary decision

The fork's current `ExtensionParser.loadFrom` creates a `DexLoader` and instantiates extension classes with `DexClassLoader` in the host app process. This is not an isolated or sandboxed execution boundary. Sonora does not copy or invoke this loader. Generic third-party Echo APK execution remains disabled pending a device-verified IPC/isolated-worker design and license/dependency review.

No Echo extension APK is installed or executed by this adapter foundation. The Media3 source factory is now connected to the service-owned player through a service API, but no extension discovery-to-playback path or physical-device online playback validation is complete.


## Media3 source integration (in progress)

The adapter now has an `EchoMediaSourceFactory` that constructs Media3 HLS, DASH or progressive sources from a validated candidate:

- Uses a dedicated OkHttp client and Media3 data-source factory per candidate.
- Preserves candidate-scoped request headers.
- Applies the Echo method/body only to the root manifest/media request; HLS/DASH child requests use GET.
- Re-checks HTTPS scheme and exact approved host for every Media3 request, including child manifests and segments.
- Disables automatic HTTP redirects. A 3xx response fails closed rather than forwarding extension-scoped headers to an unverified destination.
- Rejects non-approved child CDN hosts; provider adapters must explicitly include legitimate CDN hosts in the candidate allowlist.

This is the first Media3 source-construction layer. It is not yet wired into the playback service or exposed through the UI, and physical playback/seek/token-refresh tests remain outstanding. Redirect-following providers need a future explicit redirect resolver that validates each hop and strips sensitive headers on host changes; automatic redirects stay disabled.


### Request-policy hardening

The service-integrated `EchoMedia3SourceFactory` is the active implementation (the earlier standalone prototype was removed). It validates every requested HLS/DASH child manifest and segment against the candidate's explicit host allowlist, requires HTTPS/default port, rejects URL user-info/fragments, and disables automatic redirects. Only the root request receives the candidate's configured method/body; child requests use GET. The candidate's headers are scoped to that factory and are sent only after the per-request host check. Tests also assert that the normalized approved-host set survives mapping.


### Credential-safe Media3 request routing

The Media3 resolver now delegates each URI to a pure Kotlin `EchoRequestPolicy`, covered by JVM tests:

- The root request uses the Echo method/body and candidate headers.
- Subsequent requests to the same approved origin may reuse that origin's headers, but always use GET and never reuse the root body.
- Requests to additional explicitly approved CDN origins use GET with no inherited authorization/cookie headers.
- Every request must remain HTTPS, on an exact allowlisted host, default HTTPS port, without URL user-info or fragments.
- Automatic redirects remain disabled, so 3xx responses fail closed.

This prevents the common cross-CDN credential leak while retaining authenticated same-origin HLS/DASH segment requests. Redirect-based providers still need an explicit hop-by-hop resolver. These policy tests are separate from physical streaming tests.
