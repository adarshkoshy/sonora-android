# Android build verification and release gate

A successful Gradle build is not evidence that a requested feature is present. Every debug pre-release must be checked against the exact source commit and the APK that will be published.

## Required automated gates

1. **Source integration**
   - Feature implementation is on the release commit, not only on an unmerged or unrelated branch.
   - User-facing functionality has a visible, reachable UI entry point.
   - The UI calls the real service/ViewModel boundary; no placeholder state or fake success path.
   - The relevant navigation, state, failure, cancellation and fallback behavior has tests.

2. **Build and tests**
   - Rust formatting, Clippy and workspace tests pass.
   - Android unit tests pass.
   - Compose instrumentation passes on API 29 and API 35.
   - The UI screenshot artifact includes every newly added feature screen.

3. **APK payload inspection**
   - The APK is assembled from the same commit that is tagged and published.
   - Required service, ViewModel and screen classes are present in DEX.
   - Required native libraries are present for every packaged ABI.
   - Required foreground-service permissions and service registration are present in the packaged manifest.
   - The build identity displayed in Settings matches the APK's version name/code.
   - The APK SHA-256 and file size are recorded with the release.

4. **Release provenance**
   - The release tag resolves to the exact tested commit.
   - Release notes identify the features included and known limitations.
   - A previous APK is never reused as the artifact for a newer tag.
   - Failed, skipped or still-running checks block publication.

## Mornye-specific acceptance

- Import a valid Mornye extension package.
- Discover enabled download providers and display manifest-advertised quality labels and audio types.
- Queue a source track ID using a selected provider/quality.
- Confirm ranked fallback when the requested option is unavailable.
- Confirm progress, active cancellation, queued cancellation and terminal state.
- Confirm output staging validation and publication to `Music/Sonora`.
- Confirm the UI reports the actual selected provider, quality and whether fallback was used.
- Test foreground-service behavior on API 29 and API 35.
- Complete a real extension fixture test and physical-device test before calling the integration production-ready.

## Manual review

Before sharing a build for user testing, compare it with the previous release and verify the visible screens on-device. Confirm the expected feature can be opened and operated; do not infer feature presence from APK size, version number, workflow success, or a service class alone.

The automated APK inspection is implemented in `scripts/verify_sonora_android_apk.sh`. The main-branch pre-release workflow runs tests and APK inspection before publishing.
