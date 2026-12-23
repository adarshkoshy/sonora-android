# Sonora Android agent notes

- The Android UI direction is **Liquid Glass**, defined in `docs/ANDROID_UI_DESIGN_SPEC.md`
  under "Visual direction: Sonora — Liquid Glass". That section is authoritative.
- Any older comment, doc, or PR text describing the flat "Quiet Signal" palette as the
  target is superseded. Do not "restore" it.
- Keep playback state in Media3, keep UI in Compose, keep the desktop Rust/GPUI code
  untouched. Root `AGENTS.md` describes the desktop app, not Android visuals.
