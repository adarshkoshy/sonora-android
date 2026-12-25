# Sonora Android — UI implementation handoff

> **Purpose:** a faithful Android translation of Sonora's existing product identity. This document is an implementation brief and coordination contract for the Android coding agent.

**Do not redesign Sonora as Laya or Mornye.** Sonora owns the brand, information architecture and product behavior. Laya is an interaction-quality reference for immersive playback, artwork-aware theming and lyrics. Mornye is a reference for Android media controls, library organization and responsive behavior.

## Repository facts verified

- Android implementation: Kotlin + Jetpack Compose under `android/app/src/main/java/org/sonora/android/`.
- Main UI: `SonoraApp.kt`. It already contains the dark palette, Home/Search/Library navigation, quick picks, album/artist browsing, mini-player, full player, queue, favourites and playlists.
- Playback: Media3 `MediaController` and `PlaybackService.kt`.
- Android README lists local audio discovery, MediaStore refresh, background playback, queue operations and local playlist/favourite persistence.
- Root `AGENTS.md` describes desktop Rust/GPUI architecture. Its product rules are useful, but do not port GPUI widgets or desktop crate architecture into Android. Keep Android UI native to Compose.

## Visual direction: Sonora — Liquid Glass

The information architecture, navigation, screens and behaviors described later in this file are unchanged; what changes is the surface treatment of app chrome. Sonora retains its near-black foundation, warm readable typography and artwork-led music experience. Android 12+ uses Material You dynamic colour derived from the device wallpaper for the active accent; the neutral Sonora accent remains the fallback and text/interaction reference.

This direction replaces the earlier 'Quiet Signal' flat-panel direction. Blur and translucency are now intentional chrome materials, used with the contrast minimums below.

### Design tokens

| Token | Value | Usage |
|---|---|---|
| `sonoraInk` | `#F2F1EF` | Primary text and icons |
| `sonoraMuted` | `#9A9BA1` | Secondary text and inactive controls |
| `sonoraAccent` | `#E5E0D7` | Neutral fallback accent; dynamic wallpaper accent takes precedence on Android 12+ |
| `sonoraLine` | `#303237` | Dividers on opaque content surfaces only |
| `sonoraGlassCanvas` | `#D9101113` (~85% alpha) | Near-black base scrim when blur is unavailable |
| `sonoraGlassFill` | `#B3191A1D` (70% alpha) | Default frosted chrome fill; tune within 55–70% for contrast |
| `sonoraGlassFillStrong` | `#BF191A1D` (~75% alpha) | Mini-player and dialogs requiring stronger legibility |
| `sonoraGlassHighlight` | `#1AFFFFFF` (10% alpha) | Top-edge specular highlight |
| `sonoraGlassStroke` | `#0FFFFFFF` (~6% alpha) | Faint perimeter stroke; opaque-content fallback may use `sonoraLine` at ~40% |
| `glassBlurChrome` | `24.dp` | Navigation and scrolled top chrome |
| `glassBlurPanel` | `40.dp` | Mini-player and full-player control panels |
| `glassBlurDialog` | `48.dp` | Sheets and dialogs |

### Surface rules

- Translucent frosted surfaces are the DEFAULT for app chrome: bottom navigation bar, mini-player, full-player control panels, sheets/dialogs, and the top app bar when content scrolls behind it.
- Content surfaces (library lists, album grids and song rows) stay opaque near-black to preserve readability and scroll performance. Artwork remains the expressive surface.
- Glass is layered over a dark scrim; tune fill alpha per surface so foreground text meets the contrast floor.
- Use a 1 dp top-edge highlight and a faint stroke on the other three edges through the shared `glassBorder()` helper.
- Keep the existing 8 / 12 / 18 dp corner-radius ladder. Sheets and the full-player control panel use 18 dp.
- Android 12+ wallpaper-derived Material You accent colours may tint selected controls and subtle glass highlights. Do not hardcode a competing saturated brand accent.

### Type and geometry

- Retain the existing Inter-like editorial typography and lowercase `sonora` wordmark.
- Display headings: semibold, tight tracking, compact hierarchy. Body: regular, readable. Metadata: muted, never below accessible legibility.
- Spacing: 4 / 8 / 12 / 16 / 24 / 32 dp.
- Use Material 3 components as behavior baseline, styled with Sonora tokens. Avoid default bright Material tonal surfaces.
- Minimum touch target 48 dp. Respect status/navigation bars, display cutouts, gesture insets and font scaling.
- Text over any glass surface must maintain at least 4.5:1 contrast; if a glass fill drops contrast below that, raise the fill alpha or add a scrim until it passes.

## Screen requirements

### Home

- Preserve the “Your collection / Listen now” header pattern.
- Quick picks: compact two-column tiles with artwork thumbnails and clear track labels.
- Recently added and Albums: horizontal artwork shelves.
- Keep section title + concise supporting label hierarchy.
- Loading, permission-denied, empty-library and populated states must be distinct.
- Do not add recommendation, social or streaming-provider sections unsupported by current Android data.

### Search

- Search field is first focus target; preserve query while switching result types where current behavior supports it.
- Provide clear action and explicit no-results state.
- Result rows: artwork, title, artist/album metadata, overflow action. Row tap plays or navigates by entity type; overflow does not trigger playback.
- Keyboard open/close must not obscure result context.

### Library

- Keep Songs, Albums, Artists, Favourites and Playlists as primary categories.
- Use compact filter chips or a clear tab row; avoid a second competing navigation bar.
- Album/artist grids use consistent artwork aspect ratios and stable spacing.
- Song rows expose play, favourite and add-to-playlist actions without visual noise.
- Playlist create/delete and add-to-playlist flows preserve existing confirmation behavior.

### Mini-player

- Persistent strip above bottom navigation whenever a current track exists.
- Show artwork, single-line title, artist, play/pause and queue or next action.
- Content area opens Now Playing; controls remain independently clickable.
- Reflect actual MediaController state (buffering, playing, paused, ended), not a local optimistic boolean.
- Do not overlap system gesture areas.

### Now Playing

- Full-screen, artwork-led layout; large square artwork is the primary visual anchor.
- Track title and artist remain readable; long names wrap or truncate deliberately.
- Include seek bar, elapsed/total time, previous, play/pause, next, shuffle, repeat, favourite and queue.
- Keep playback state synchronized with Media3 and notification/session controls.
- Add lyrics only when Android data layer can supply them. Do not show a dead tab or fabricate synchronized lyrics.
- Laya reference: word-synced lyric emphasis and artwork-aware ambient treatment. Optional enhancements, not reasons to change Sonora's base palette.
- Mornye reference: clear quality/status metadata and focused control grouping.

### Queue

- Show current item distinctly and preserve queue order.
- Selection, removal, reordering and clear confirmation map to actual player queue state.
- If drag reorder is introduced, retain an accessible non-drag alternative (move up/down) and announce reorder outcomes to TalkBack.

## Interaction and motion

- Short, restrained transitions (approximately 150–220 ms) for screen/sheet changes; no decorative constant motion.
- Artwork may crossfade on track changes. Blur is a chrome material, not a content effect: frosted layers blur what scrolls behind them; content itself is never blurred. Transitions remain 150–220 ms.
- Press, selected, disabled, loading and error states must be distinguishable.
- Haptics only for meaningful actions (e.g. completed reorder), respecting system settings.
- Back navigation: close modal/sheet first, then Now Playing, then return through existing destination hierarchy. Never lose current queue or playback state.

## Architecture guardrails

- Keep UI in Compose. Extract reusable composables/tokens rather than expanding one monolithic composable.
- Centralize colors, typography, spacing and shapes in a Sonora theme file (e.g. `SonoraTheme.kt`); replace repeated literals in `SonoraApp.kt` with theme references without changing the visual values above.
- Keep playback state sourced from Media3 controller/service. UI must not become a second playback state machine.
- Keep MediaStore/library work outside composable render paths; expose observable state to Compose and avoid polling the controller every 500 ms if a listener/flow can provide updates.
- Persist favourites/playlists through existing storage mechanism or a repository abstraction; do not put persistence logic into visual components.
- Preserve stable keys in lazy lists and avoid recomposition-heavy derived work in item lambdas.
- Add content descriptions to icon-only actions; ensure TalkBack order, selected state and slider semantics are meaningful.
- Do not alter desktop Rust/GPUI code for this Android UI task.

## Acceptance criteria

1. Existing core features remain functional: library discovery, Home/Search/Library, favourites, playlists, mini-player, Now Playing and queue.
2. All screens use tokenized Sonora palette and consistent typography/spacing.
3. Playback UI stays synchronized with Media3, including notification/lock-screen actions.
4. Empty, loading, permission-denied, error and populated states are covered.
5. Touch targets and TalkBack labels/state are verified.
6. UI is checked on a compact phone and a large phone; landscape and large-font layouts do not clip critical controls.
7. Android debug build succeeds and screenshots are attached for Home, Library, Now Playing and Queue.
8. Features outside current Android capabilities are called out as follow-up work, not silently implied by a mockup.

## Reference projects

- Sonora product/source: https://github.com/sonorahq/sonora
- Android implementation: https://github.com/adarshkoshy/sonora-android
- Laya interaction reference: https://github.com/impin2rex/Laya
- Mornye Android/media UX reference: https://github.com/mornyeapp/Mornye

## Coordination request

Please respond on the pull request with:

1. Whether you accept this visual direction and implementation boundary.
2. Which Android files/components you intend to change.
3. Any conflict with current architecture or feature scope.
4. Proposed sequence: theme tokens → shared components → Home/Library/Search → mini-player/Now Playing/Queue → accessibility and device QA.

Do not begin a broad rewrite before confirming files and boundaries.


## Approved visual-reference addendum (2026-12-22)

The product owner has approved the supplied six-screen reference as the Android visual target: Home, Now Playing, Search, Library, Settings and Queue, with five primary destinations (Home, Search, Library, Sessions and Settings).

### Updated visual treatment
- Preserve Sonora's near-black canvas and layered dark panels.
- Use the Android 12+ Material You wallpaper-derived accent as the single active interactive accent; use Sonora's neutral `#E5E0D7` fallback before Android 12. The violet/teal hues visible in the supplied reference are not fixed brand colors and must not override the system wallpaper accent. Positive/available states may use semantic styling only when it remains derived from the active system palette and passes contrast checks; artwork remains the dominant expressive color.
- Keep typography, dividers, card radii and touch targets consistent with the tokens in `SonoraTheme.kt`.
- The reference is an information-architecture and visual target, not evidence that every depicted provider or advanced feature is already available.

### Capability truthfulness
- Local files are the currently available Android source.
- Provider rows/cards must report actual connection state from the provider layer; until it exists, show “Not connected” / “Unavailable” rather than a connected badge.
- Sessions, synchronized lyrics, EQ, advanced audio quality, normalization, sleep timer, downloads and casting must be disabled or clearly identified as unavailable until a real implementation is integrated.
- Search must label its current scope as on-device/local until provider search exists.
- Settings must report actual Android capability state and must not expose inert switches.
- Queue and Now Playing continue to operate through Media3; do not add a second playback state store.

### Screen map
- **Home:** Sonora header, source/filter chips, Sessions availability card, quick picks, recent tracks, albums and connected-source status.
- **Now Playing:** artwork-led player, title/artist, seek/progress, transport, shuffle/repeat, favourite, queue and explicit lyrics/audio capability state.
- **Search:** local search with clear source attribution and no fabricated cross-provider results.
- **Library:** songs, albums, artists, favourites and playlists.
- **Sessions:** honest unavailable/empty state until the session service and invite protocol are implemented.
- **Settings:** provider/account status, library permission/storage status, playback/audio capabilities and About information.
- **Queue:** current item, reorder/remove/clear behavior connected to Media3.

The implementation is staged. A visible section is not considered functional parity until its data source, operations, persistence, tests and device QA are complete.

## Mobile UI quality addendum (2026-12-24)

The external `ceorkm/mobile-app-ui-design` guide is adopted as a quality checklist, not as a replacement design system or implementation dependency. Its React/Tailwind examples are not applicable to this native Compose app.

### Sonora-specific application
- Preserve the approved Liquid Glass material boundary: blur/translucency belongs to navigation and playback chrome; dense library content remains opaque and readable.
- Keep the 4/8 dp spacing rhythm. Prefer 8, 12, 16, 24 and 32 dp relationships; use 24 dp page gutters and card padding where the layout supports it.
- Keep a restrained type scale and use size, weight and opacity for hierarchy rather than adding competing accent colours or decorative gradients.
- Keep primary playback and navigation actions reachable in the lower thumb zone, with minimum 48 dp interactive targets and independently clickable row actions.
- Search must never imply remote coverage while it is local-only. Empty and unavailable states should explain the current capability and the next useful action without suggesting a feature is connected.
- Provide distinct loading, permission-denied, empty, populated and error states; do not fabricate content or status.
- Reserve expressive motion for meaningful transitions and completed user actions. Avoid constant decorative animation.
- Treat Now Playing and the transition into playback as the primary emotional moment: artwork, track identity and transport controls should remain the visual focus, while the final state after actions should provide clear feedback.

### Implementation checks
- Check each destination at compact and large widths, with large font scaling and the keyboard visible.
- Check 48 dp touch targets, TalkBack labels/order, contrast on glass, truncation/wrapping and bottom-chrome clearance.
- Keep the same interaction logic and component geometry across Home, Search, Library, Sessions and Settings. Do not introduce per-screen visual languages.
- The external guide's recommendations are applied only where they do not conflict with Android platform conventions, accessibility, current product capabilities or this approved Sonora specification.

## UI Skills engineering checklist (2026-12-24)

Reviewed `ibelick/ui-skills` and selected its `baseline-ui`, `fixing-accessibility`, and `fixing-motion-performance` guidance. These are agent workflow/checklist skills, not Android UI libraries. Their Tailwind, React, DOM, ARIA and CSS prescriptions are not copied into this Kotlin/Compose project; use the equivalent native Android/Compose APIs.

### Baseline and visual craft
- Use existing Sonora theme tokens and component primitives before introducing new values or one-off surfaces.
- Keep one wallpaper-derived accent per view; avoid competing accent colours, glow, decorative gradients and unnecessary shadow layers.
- Preserve the established typography hierarchy, spacing rhythm and opaque-content / Liquid Glass-chrome boundary.
- Empty states must communicate the actual state and expose one useful next action when one exists. Do not add fake actions for unavailable capabilities.
- Use sentence-case labels, deliberate truncation/wrapping and tabular numerals for time/duration values.

### Compose accessibility translation
- Every icon-only action must have a meaningful Compose content description; decorative icons should use null descriptions.
- Prefer native Material 3 controls and semantics. Do not add redundant semantics or custom focus/keyboard behavior when Compose already provides it.
- Maintain 48 dp minimum touch targets, including queue reorder controls; keep independently actionable row controls separate from row playback.
- Dialogs and menus must support platform Back/Escape dismissal, sensible focus behavior and restoration through their native Compose primitives.
- Verify TalkBack names, selected/current state, disabled state, progress/seek semantics, contrast on glass, font scaling and keyboard visibility.

### Motion and rendering performance
- Do not add animation unless it communicates navigation, state change or action feedback.
- Prefer Compose animation of alpha/scale/translation over continuously animating size, position or other layout-affecting values.
- Never continuously animate large blur surfaces or the Haze blur radius. Keep backdrop blur static while content scrolls behind the chrome.
- Avoid unbounded animation loops and off-screen animation work; honor Android animator duration scale and reduced-motion expectations.
- Keep transitions within the approved 150–220 ms range and avoid animating large artwork or full-screen surfaces without a clear product reason.

### Review scope
- Apply the smallest targeted correction first; do not migrate UI or animation libraries to satisfy a web-specific skill.
- Validate on API 29 and API 35, compact and large layouts, and with TalkBack / large font scale. Record any check that cannot be automated as outstanding rather than claiming it passed.
- Source: https://github.com/ibelick/ui-skills (MIT); relevant skill content is published at https://github.com/ibelick/skills.
