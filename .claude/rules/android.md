---
paths:
  - "mobile/**/*.kt"
  - "mobile/**/*.xml"
  - "mobile/**/*.kts"
---

# Android (Ftracker)

Follow `mobile/AGENTS.md`. This rule is conventions only.

- XML layouts, ViewBinding, Fragments, Navigation Component, Material 3. Do not add Compose.
- MVI: sealed `*Event` in, immutable `*UiState` out (`StateFlow`), one-shot `*Effect` (`SharedFlow`). Fragments call `viewModel.onEvent`.
- Feature packages: `presentation` / `domain` / `data`. Domain has no Android UI types.
- Repositories from `FtrackerApplication`. Do not add Hilt/Koin.
- Explicit Kotlin types on vals, params, and returns. No blank lines inside a function.
- Amounts are `Long` paise. Colors/dimens/strings belong in `res/`, not literals.
- Room version bumps need a `Migration` plus exported schema under `mobile/schemas/`.
- One `:app` module. No `READ_SMS` unless explicitly requested.

Example MVI surface: `mobile/app/src/main/java/com/ftracker/mobile/feature/notifications/presentation/NotificationsViewModel.kt`
