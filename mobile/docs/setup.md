# Ftracker Mobile Setup

## Purpose

The mobile application is the local-first hub for Ftracker. It collects finance-like transaction notifications, persists reviewable candidates on the device with Room, and exposes a controlled local-network sync surface for the web dashboard.

This document covers the Android project conventions and the durable inbox foundation. Inbox review UX (card + compact, categories) is in [`inbox.md`](./inbox.md). Local Sync Mode (Ktor) is documented in [`local_sync.md`](./local_sync.md). The Phase 3 dashboard lives in [`../../web/`](../../web/).

## Technology decisions

- Native Android with Kotlin.
- One `app` module until the project has a demonstrated need for additional modules.
- Kotlin DSL for Gradle configuration.
- XML layouts with ViewBinding.
- Material 3 with a `DayNight` theme.
- AndroidX Activity, AppCompat, Core KTX, and ConstraintLayout.
- Java and Kotlin target 17.
- Minimum Android API 26, compile and target API 35.
- Kotlin 2.3.21, KSP 2.3.10, AGP 8.10.1.
- Coroutines and Flow for asynchronous work and observable state.
- Feature-first Clean Architecture for domain boundaries.
- MVI at the presentation boundary: user actions become events, the ViewModel produces immutable state, and the UI renders that state.
- Navigation Component with bottom navigation for Home, Inbox, and Spends. Accounts is reached from Home and Settings; Spends → Organise holds Merchants, Rules, Categories, Budgets, and Settings.

Room is wired for the transaction inbox (card review + compact list; see [`inbox.md`](./inbox.md)). Local Sync Mode uses an explicit foreground-service lifecycle; see [`local_sync.md`](./local_sync.md).

## Architecture

The intended flow is:

```text
Android framework or UI
        |
        v
Presentation: Fragment + ViewBinding + MVI ViewModel
        |
        v
Domain: use cases + repository contracts + domain models
        |
        v
Data: Room, notification parsing, and repository implementations
```

The domain layer must not depend on Android UI classes. Data sources and framework services stay behind repository or service interfaces. The mobile database remains the source of truth; the browser is a temporary client of the mobile app.

Automatic Android backup is disabled because finance alert text is sensitive. Explicit export/backup should land before any sync feature.

CSV export and import are documented in [`csv_export.md`](./csv_export.md). Both use Android's system file picker so the user chooses the file explicitly. Export writes approved, non-deleted transactions by default and can optionally include unsupported raw finance alerts for parser debugging. Import merges a Ftracker ledger CSV and skips ids already on the phone. The CSV file is plain text; encrypted backup remains a separate future slice.

## Folder structure

```text
mobile/
  app/
    src/main/
      java/com/ftracker/mobile/
        core/
          common/          # Shared non-feature utilities and result types
          database/        # Room database setup when persistence is added
          network/         # Ktor and local-network setup when sync is added
          notifications/   # Notification listener and parser infrastructure
          ui/              # Shared UI helpers and theme-facing components
        feature/
          home/
            data/
            domain/
            presentation/
          settings/
            data/
            domain/
            presentation/
        MainActivity.kt
      res/
        drawable/
        layout/
        values/
        values-night/
  docs/
    setup.md
    inbox.md
    transaction_parser.md
    supported_transaction_patterns.md
    local_sync.md
    csv_export.md
```

Only the compiling shell is created initially. Feature packages should be added when their first real use case is implemented; empty packages are not a requirement.

### Feature layers

- `data`: framework-facing data sources, Room DAOs, DTOs, mappers, and repository implementations.
- `domain`: business models, repository interfaces, and single-purpose use cases.
- `presentation`: Fragments, ViewModels, immutable UI state, events, and one-shot effects.
- `core`: capabilities shared across more than one feature, not a dumping ground for feature-specific logic.

## UI and theme conventions

The UI follows a minimalist, information-first direction:

- Prefer clear hierarchy, generous but consistent spacing, and compact data presentation.
- Avoid decorative elements that do not improve comprehension of financial data.
- Use Material 3 components and semantic theme attributes.
- Do not hardcode colors in layouts or Kotlin code.
- Add shared dimensions, strings, and colors to resources.
- Keep light and dark palettes intentionally related while maintaining sufficient contrast.

Colours, type, spacing, radius and motion tokens (`p_*` primitives, `c_*` theme colours, `TextAppearance.Ftracker.*`) live in `app/src/main/res/values/` with dark colours in `values-night/`. `themes.xml` maps them to Material roles; system-bar flags are in `bools.xml` (`ftracker_light_system_bars` is true in light and false at night). Layouts use `?attr/colorOnSurface`, `?attr/textAppearanceBodyMedium` and similar attributes. See `docs/design-tokens.md` for the full list.

Settings → Appearance lets the user pick System default, Light, or Dark. The choice is stored in the existing `ftracker_prefs` store. `FtrackerApplication.onCreate` applies it with `ThemePreference.applyTo` before the first activity: AppCompat night mode, and on Android 12+ `UiModeManager.setApplicationNightMode`, so the splash and the status and navigation bar icons follow the app theme. The Appearance row sits below Reminders; Spending and Sync Mode stay at the top of Settings.

## Naming and coding conventions

- Packages use lowercase dot-separated names.
- Classes use PascalCase.
- Functions and properties use camelCase.
- Boolean properties use `is`, `has`, or `can` prefixes.
- Types and return values are explicit in Kotlin.
- Prefer immutable state and data classes.
- Keep functions short and focused.
- Use repository interfaces in the domain layer and implementations in the data layer.
- Keep Android-specific code at the framework boundary.

## Prerequisites

- JDK 17 available to Gradle (`java -version`).
- Android SDK with platform API 35 and platform-tools (`adb`).
- `ANDROID_SDK_ROOT` (or `ANDROID_HOME`) pointing at the SDK, e.g. `~/Android/Sdk`.
- A physical Android phone (API 26+) with USB debugging enabled.

You can also open `mobile/` in Android Studio; the CLI steps below are enough to build and run on a device.

## Run on a phone over ADB

All Gradle commands run from the `mobile/` directory.

### 1. Enable USB debugging on the phone

1. Settings → About phone → tap **Build number** seven times to unlock Developer options.
2. Settings → Developer options → enable **USB debugging**.
3. Connect the phone with USB. Accept the RSA fingerprint prompt on the device if shown.

### 2. Confirm ADB sees the device

```shell
adb devices
```

You should see a device listed as `device` (not `unauthorized` or `offline`). If the list is empty, check the cable, USB mode (File transfer / MTP), and that you accepted the debugging prompt.

Wireless debugging (optional, Android 11+): pair once with `adb pair <ip>:<pairing-port>`, then `adb connect <ip>:<debug-port>`, then use the same install/run commands.

### 3. Install and launch the debug build (side-by-side)

Debug installs as **Ftracker Dev** with application id `com.ftracker.mobile.debug`. It does **not** replace a release/daily install of `com.ftracker.mobile`.

```shell
cd mobile
./gradlew :app:installDebug
adb shell am start -n com.ftracker.mobile.debug/com.ftracker.mobile.MainActivity
```

The component gallery is debug-only and is not linked from Settings. After `installDebug`:

```shell
adb shell am start -n com.ftracker.mobile.debug/com.ftracker.mobile.gallery.ComponentGalleryActivity
```

`installDebug` builds the debug APK and installs it beside the daily app. Launcher label: **Ftracker Dev**.

Enable notification access for **Ftracker Dev** (separate from daily Ftracker). For ADB-only testing without capturing into the daily app:

```shell
adb shell cmd notification disallow_listener com.ftracker.mobile/com.ftracker.mobile.core.notifications.FtrackerNotificationListener
adb shell cmd notification allow_listener com.ftracker.mobile.debug/com.ftracker.mobile.core.notifications.FtrackerNotificationListener
```

Do not run Sync Mode on both apps at once (both bind local port `8080`).

To build without installing:

```shell
./gradlew :app:assembleDebug
```

APK path: `app/build/outputs/apk/debug/app-debug.apk`. Install manually with:

```shell
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 4. Signed release build

Version lives in `app/build.gradle.kts` (`versionName`, and `versionCode` = major·10000 + minor·100 + patch, e.g. 1.0.0 → 10000, 1.2.3 → 10203). Bump both for every release.

The release keystore is never committed. Put its path and passwords in `~/.gradle/gradle.properties` (mode 600):

```properties
FTRACKER_RELEASE_STORE_FILE=/home/<you>/.android/ftracker-release.jks
FTRACKER_RELEASE_STORE_PASSWORD=...
FTRACKER_RELEASE_KEY_ALIAS=ftracker
FTRACKER_RELEASE_KEY_PASSWORD=...
```

Losing the keystore means future releases cannot update an installed app (uninstall wipes the local ledger), so back it up offline. Without these properties `assembleRelease` produces `app-release-unsigned.apk`.

```shell
(cd ../web && npm ci && npm run build)   # dashboard assets bundled into the APK
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
gh release create v1.1.0 app/build/outputs/apk/release/app-release.apk#ftracker-1.1.0.apk --title "Ftracker 1.1.0" --notes "..."
```

### 5. Useful ADB checks

```shell
# Confirm both packages can coexist
adb shell pm path com.ftracker.mobile
adb shell pm path com.ftracker.mobile.debug

# Stream logcat for the debug app
adb logcat --pid="$(adb shell pidof -s com.ftracker.mobile.debug)"

# Inbox card UI e2e (notification access + preferably empty inbox)
./docs/inbox_review_e2e.sh

# Uninstall only the debug app (daily install stays)
adb uninstall com.ftracker.mobile.debug
```

Daily application id: `com.ftracker.mobile`. Debug application id: `com.ftracker.mobile.debug`. Component namespace / activity class: `com.ftracker.mobile.MainActivity`.

## Next setup-adjacent steps

1. **M3 Statements** — broader bank statement parsers / formats beyond SBI savings + HDFC CC.
2. **M4 Durability** — explicit encrypted Room backup (CSV export already exists; see [`csv_export.md`](./csv_export.md)).
3. Keep expanding bank fixtures only when real Inbox misses appear; document each in [`supported_transaction_patterns.md`](./supported_transaction_patterns.md).

**M2 Reconciliation** (2026-07-21): statement import matches notification captures (reference or unique same-day amount on the account) and surfaces `statement_only` misses on the Import page — see [`local_sync.md`](./local_sync.md).

Each slice should include its smallest relevant test or build check.

## Capture reliability (Phase 5)

- Unsupported bank formats remain in Inbox as raw text (compact view); data stays on-device (`parser_miss_hint` on compact Inbox).
- Some OEMs pause background apps. Settings → Capture reliability has **Notification access** and **Battery optimization** buttons. Home shows “Capture may be paused” if notification access is on but the listener disconnected (`CaptureHeartbeat`).
- Sync Mode failures do not wipe Room. Reconnect on a trusted LAN; Open dashboard from Settings when Sync is on.
- Web dashboard honors `prefers-reduced-motion` and visible keyboard focus.

