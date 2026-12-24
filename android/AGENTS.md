# Sonora Android agent notes

- The Android UI direction is **Liquid Glass**, defined in `docs/ANDROID_UI_DESIGN_SPEC.md`
  under "Visual direction: Sonora — Liquid Glass". That section is authoritative.
- Any older comment, doc, or PR text describing the flat "Quiet Signal" palette as the
  target is superseded. Do not "restore" it.
- Keep playback state in Media3, keep UI in Compose, keep the desktop Rust/GPUI code
  untouched. Root `AGENTS.md` describes the desktop app, not Android visuals.
- For Compose work, follow `docs/ANDROID_RELEASE_VERIFICATION.md`: screen-level
  state belongs in ViewModels, UI collects flows lifecycle-aware, and UI behavior is
  tested with semantic matchers on API 29 and API 35.
- Use the Android engineering references listed in that document for emulator debugging,
  screenshots, and native-boundary review. They are guidance, not app dependencies.
- Coordinate visual changes with the design AI and preserve its latest Liquid Glass
  direction; do not replace feature wiring with placeholder UI or redesign screens
  independently.
