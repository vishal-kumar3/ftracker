---
paths:
  - "mobile/**/res/**/*.xml"
  - "mobile/**/core/ui/**/*.kt"
  - "mobile/**/*Fragment.kt"
  - "mobile/**/*Adapter.kt"
  - "mobile/**/*Activity.kt"
  - "web/**/*.svelte"
  - "web/**/*.css"
---

# Design tokens

- Target: the 2026 redesign, Figma "ftracker — Redesign 2026 Vishal" (https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD).
- Use tokens for color, type, spacing, radius, and motion: `res/values` + `res/values-night` on Android, `web/src/app.css` custom properties on web. No raw hex or dp/px on new or changed attributes; existing layouts still have literals.
- Light and dark are both required.
- Motion uses the motion tokens (quick/standard for UI transitions, emphasized/slow only for hero moments) and honors reduce-motion. A balance may animate once on change, never loop.
- Names are identical on both platforms: Android `p_` / `c_` (`c_surface_canvas`), web `--p-` / `--c-` (`--c-surface-canvas`). `web/src/designTokens.test.ts` enforces parity and contrast.
- Token list, role mapping, how to add a token, and what is unmapped: `docs/design-tokens.md`.
