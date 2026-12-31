# Mobile (`mobile/`)

Native Android app. One `:app` module. XML + ViewBinding + Fragments. Material 3 DayNight, themed by the 2026 design tokens (design-tokens.mdc). No Jetpack Compose, no extra modules, no DI framework.

Package: `com.ftracker.mobile`. JDK 17, minSdk 26, compile/target 35. Kotlin 2.3.21, AGP 8.10.1, Room 2.8.4, Ktor 3.5.1.

Human docs: `docs/setup.md`, `docs/inbox.md`, `docs/transaction_parser.md`, `docs/supported_transaction_patterns.md`, `docs/local_sync.md`, `docs/csv_export.md`. Living audits (repo root): `docs/canvases/plan-implementation-gaps.canvas.tsx` (is this built?), `docs/canvases/real-user-ux-audit.canvas.tsx` (phone daily-use). Open the matching one before Inbox/Home/Accounts/parser/Sync UI work. After e2e is green and every bug found in testing is fixed, update the matching `docs/*.md` plus those canvases.

## Layout

```text
app/src/main/java/com/ftracker/mobile/
  FtrackerApplication.kt      # composition root; applies Appearance before the first activity
  MainActivity.kt             # bottom nav host
  core/
    database/                 # Room + migrations
    notifications/            # NotificationListenerService
    transactions/             # parser (framework-free)
    network/                  # Ktor Sync Mode
    ui/                       # money format, insets, haptics
      components/             # 2026 compound views (not wired into screens)
  feature/
    home/                     # period spend + attention
    notifications/            # Inbox UI (card review + compact list)
    accounts/                 # cards, statements, due reminders
    transactions/             # inbox repo, CSV, statement import
    budgets/                  # category caps (Spends → Organise → Budgets)
    rules/                    # merchant → category (Spends → Organise → Rules)
    counterparties/           # Spends → Organise → Merchants: list, detail, Link this UPI ID
    settings/                 # Sync Mode, capture help, Spending → Budgets/Rules/Counterparties/auto-file, Appearance
app/src/main/res/             # layouts, values, values-night, navigation
schemas/                      # Room export (keep in lockstep with version)
```

Bottom nav: Home, Inbox, Spends (`res/menu/main_bottom_navigation.xml`, `res/navigation/main_navigation.xml`). A tab always opens that tab's first screen; `MainActivity` pops to Home instead of saving and restoring per-tab stacks. Card covers are the 12 entries of `CardLook` (hex stored in `accounts.colorHex`; new accounts take the least-used one). Accounts is reached from Home, Month, Settings, and first run; card detail is nested from Accounts. Spends → Organise opens Merchants, Rules, Categories, Budgets, and Settings (no fifth tab). Inbox options hold CSV export/import and clear; Settings holds Sync Mode (laptop) and CSV export/import rows. Settings → Appearance stores System default, Light, or Dark in `ftracker_prefs` and `FtrackerApplication.onCreate` applies it with `AppCompatDelegate.setDefaultNightMode` before the first activity draws. Night mode selects `values` or `values-night`, including `ftracker_light_system_bars`.

## Layers

Feature packages use `presentation` / `domain` / `data`:

- **presentation:** Fragment + ViewBinding, `*ViewModel`, immutable `*UiState`, sealed `*Event`, one-shot `*Effect` (`SharedFlow`). UI calls `viewModel.onEvent(...)`.
- **domain:** models, repository interfaces, pure helpers (`PeriodSpend`, `HomeLedgerItems`, `AccountMetrics`, `StatementLineMatcher`). No Android UI types.
- **data:** Room entities/DAOs, repository implementations, exporters.
- **core:** shared by more than one feature. Do not park feature-only logic here.

ViewModels take `Application` and cast to `FtrackerApplication` for repositories. Match that, do not introduce a ViewModel factory graph. Settings is the exception: `SettingsViewModel` is a `ViewModel` whose public constructor still takes `Application` and wires Sync start/stop as lambdas, and `SettingsFragment` passes that constructor through `viewModels { }`, so unit tests never build an `Application`.

Canonical MVI example: `feature/notifications/presentation/NotificationsViewModel.kt`.

## Kotlin conventions (this codebase)

- Explicit types on properties, parameters, and return values.
- No blank lines inside a function.
- `data class` for state; `sealed interface` for events/effects/results.
- Boolean names: `isReviewed`, `hasParsedTransaction`, `can…`.
- Functions start with a verb. Booleans: `isX` / `hasX` / `canX`.
- Colors/dimens/strings live in resources. Use `?attr/…` in layouts, not hardcoded hex.

## Persistence

- `FtrackerDatabase` version **26**. Additive changes need `MIGRATION_N_N+1`, `exportSchema` JSON under `mobile/schemas/`, and an update to `FtrackerDatabaseMigrationTest`. `user_alert_templates` stores local teach-the-parser rules.
- Capture looks up counterparties by VPA first and name alias second, then autofills missing merchant/category fields. User approve/edit learning creates or links the counterparty and identifiers; parser and money-in system assignments never teach categories.
- Capture prefers exact account identity, then an unambiguous three/four-digit suffix. No digits require one live issuer/kind match. The Accounts approval dialog offers a confirmed wrong-issuer card merge; the tombstone routes later captures to the retained card. See `docs/transaction_parser.md` for transfer and merge rules.
- Fingerprint dedupe on `captured_alerts` (`AlertFingerprint`: package + notification key + title + text; the same package, title and text under another key posted within ±60 s (`findAlertRepost`) is also one alert, so a Gmail re-post is stored once). Exact duplicates refresh `lastSeenAtEpochMs`. Possible duplicates are flagged (`possibleDuplicateOfId`) for a valid explicit reference with matching type, amount, and a ±3-day IST window, or when amount, identified account (or, when either row has no identified account, the same source bank), close time, and similar merchant (known gateway prefix and legal suffix stripped) agree, and on a bank-only match a date-only row needs a merchant on both rows; approving one as a new spend clears the flag, and Undo re-flags it unless that candidate already points back at this row (no two-way links). Rejecting a row clears links pointing at it.
- `reparseUnmatchedAlerts()` runs on process start. Newly matching formats become candidates; gate failures are dismissed. After built-in patterns miss, sender-scoped `user_alert_templates` may parse the alert at confidence 0.60 so it stays in Inbox.
- Approve/edit sets `isReviewed = true`. Reject tombstones. Unmatched finance-like alerts stay in Inbox until dismissed. Feedback is a compact dismissible toast (`ToastView`): Inbox undo sits under the toolbar while the card is on screen; Home uses `homeToast` above Add a spend; other screens use the activity toast above the bottom nav. `showAnchoredSnackbar` keeps its name and shows that toast. Swipe or tap the message to dismiss; Undo stays a separate action.
- Spends → Organise → Budgets, Rules, and Merchants persist to Room (`replaceBudgets` / `replaceRules`; counterparties via `CounterpartyLearner`). Caps exclude income/transfer/refund/cashback/repayment. Rules apply on Inbox approve when `categoryId` is null. Settings → Auto-file familiar spends (`inbox_auto_file_familiar`, default on) can skip Inbox for a debit whose counterparty or merchant rule already has a reviewed debit in that category. Settings groups Capture, Spending, Laptop (Sync Mode), and App (due reminders, Appearance) as list rows under a local-only privacy banner.
- Inbox card review: swipe right approves; swipe left rejects (same map as compact). The card stays off-screen until the next id, and buttons plus accessibility actions are ignored until then. Discard / compact left-swipe rejects (or dismisses unmatched) with toast undo. The undo toast sits under the toolbar while the card is on screen. Compact swipe paint uses `c_swipe_approve` / `c_swipe_discard`. Compact parsed rows show Discard / Edit / Approve; unmatched show Not a spend and Teach. The card is a `TriageCardView` paper slip (account, payee, amount, time, confidence, position, bank message toggle) that fits without an inner scroll, with category chips below: 2 (3 at ≥400dp) plus **More**, suggested first, then 90-day usage rank (`CategoryUsageRanking`, snapshot on Inbox resume); taps never reorder. **More** opens a sheet in the same order to search or create (name + emoji). A possible duplicate swaps chips and buttons for the matching row and **Two spends** / **Same spend**. Approving one credit-card row with no limit asks for the limit before the row is filed. Compact unsupported hint shows only when unmatched alerts exist.
- Category chips list budgetable `CategoryStore` ids (`BudgetableCategories`) plus the current `categoryId` so a refund already on the row can stay selected. Add searches labels and creates only when none match. One `categoryId` per transaction. Approve still applies a matching merchant rule when `categoryId` is null. Card confidence shows only below High (Medium or Low), with a why line from stored parse reasons. The card also shows a stored VPA, UTR/reference, or counterparty account mask in full.
- Account match: bank + last digits + instrument kind (`AccountMatcher`); no account is created without identifying digits, and a bank account never upgrades into a credit card. A vague `CARD` alert resolves only to the single saved account whose digits or issuer alias matches across any bank or kind; zero or multiple matches leave it unassigned and create no account. Unapproved accounts stay out of available; their reviewed rows still count in period spend (Combined). Dues still show; tapping the row opens Approve (name + last digits + credit-card limit). Credit cards require a positive limit on add/edit/approve through `AccountApproval` so available / utilization can compute. Reward rate is entered as percent and stored as `rewardBaseBps`. UI copy uses Credit card / Bank account / Open / Paid, not raw enums. Accounts Add is a header button (no FAB). Add and Edit account open bottom sheets with type chips; credit-card limit shows only for Credit card. Statement day is on card-detail Edit, which is the path that saves it. Mark paid on the due list offers toast Undo.

## Parser

Flow is documented in `docs/transaction_parser.md`. Do not skip the fixture-first loop:

1. Synthetic fixture in the real notification format → failing test in `RegexTransactionParserTest.kt` or `EmailAlertParsingTest.kt`, plus a corpus line in `ParserCorpusTest`.
2. One `BankTransactionPattern` in `IndianBankTransactionPatterns.kt` **above** generic fallbacks.
3. `./gradlew :app:testDebugUnitTest`.

First regex wins. Zero-width characters are stripped and NFKC normalization runs before the finance gate. Occurrence time parsing supports ISO timestamps, `Date:` labels, 24-hour/AM-PM times both before and after the date, with 12 a.m./p.m. converted correctly. The bank comes from a trusted sender first (an SMS sender id as the title, or any title from an SMS or email app), then the pattern, package, and body (word-bounded, payee side skipped); a Gmail group summary is split into one input per `EXTRA_TEXT_LINES` line (`NotificationBundle`) only while none of its emails shows on its own; `com.android.shell` posts are captured only in a debuggable build. `parseStatement` (credit-card bill due) runs before transaction patterns. Order comments in `IndianBankTransactionPatterns` are load-bearing (e.g. `spent … at` must not fall through to Axis UPI; `generic-debit-no-balance` sits above `generic-debit` but yields when `avl|available|bal` remains). `onListenerConnected` / `onListenerDisconnected` write `CaptureHeartbeat` prefs; Home and Inbox use that instead of treating notification-access-on as “Capture is on”. Home shows Needs you, the all-clear line, or the first-run welcome only after `periodSpend` has loaded. Due reminders default off; Settings prompts POST_NOTIFICATIONS / exact-alarm when the user turns the switch on. A one-shot privacy rationale shows if the listener was already granted (OEM / `allow_listener`) before the user tapped Turn on capture.

Refunds / cashback / repayment / bill-payment: `MoneyInSignals.classify` → tag + category; auto-approve unless a possible duplicate, confidence below 0.70, or cashback / repayment with no identified account (those wait in Inbox). Familiar merchant debits may also skip Inbox (`FamiliarSpendAutoApprove`) and land tagged `auto_filed`; see `docs/inbox.md`. A digitless card repayment goes to the issuer's only active credit card; a second repayment alert for the same card, amount and IST day is dismissed as evidence (no second credit). `CC BILLPAY` bank-app payments are `bill_payment` debits. `PeriodSpend` nets `refund`/`cashback` credits and skips repayment/bill-payment debits. Home hero sums **reviewed** rows only and skips flagged possible-duplicates. Pace and per-day amounts are whole rupees from `HomeUiState.nowEpochMs`. Recent rows with a null amount say **Unparsed amount**. Home **This month** lists reviewed spends (`HomeLedgerItems.forCurrentMonth`) with merchant/category search and tap-to-edit (`editAndApprove`). Home **Add a spend** calls `createManual` (synthetic `manual.entry` alert, `isReviewed = true`) from a bottom sheet with amount, merchant, category chips, and Paid with; extras stay behind More. Cash without an approved account still appears in the month list. The Home scroll stops above Add a spend so This month rows stay tappable.

Home comparison (`docs/features/spending-insights.md`): `HomeViewModel` runs `SpendComparison.compare` for the persisted `SpendChoice` scope (Combined, one account, or a selected set of two or more approved accounts) (`SpendChoicePreferences`, `ftracker_prefs`; defaults to this IST calendar month, previous period, same-day-to-date, Combined). Combined includes cash and unapproved-account rows; Selected keeps only those accounts. Selected defaults to the calendar month and shows spend only (no Combined budget, no one-card available). Phone persist `insights_scope_accounts`; old `insights_scope_account` still loads. The hero total, label, and ledger follow the chosen period via `PeriodSpend.forPeriod` / `HomeLedgerItems.forPeriod`; the monthly budget cap is prorated (30-day month) for non-calendar-month periods. The card shows the delta in rupees first; tap **Tap to see what moved** for top 3 category (gross) and merchant (net) causes, days and per-day when `showPerDay`, and the label "Counts reviewed spends only". Home "What changed" (`InsightStrip.pick`, `item_insight.xml`) lists up to 5 insights (one-offs, budget pace in Combined scope, card due, new habits, upcoming recurring; the change insight stays off while the comparison card is visible); a card-due insight opens card detail, any other tap lists the rows and a row opens the bridge's correction dialog (`SpendBridgeSheet.showRows`), which from the strip also offers Change category; a recurring insight's list offers Not recurring (tags the newest row with room `not_recurring`, `MoneyKindTags.notRecurringTarget`). Both save with a toast Undo (`HomeEffect.ShowUndo`). Change `InsightStrip` and `web/src/lib/analytics/insightStrip.ts` together. `SpendComparisonParityTest` reads the web fixture `web/src/lib/analytics/spendComparison.fixture.json`; change engine rules on both sides together.

ADB fixtures: `docs/supported_transaction_patterns.md`, `docs/post_test_notifications.sh`, inbox UI `docs/inbox_review_e2e.sh`, and Home totals `docs/home_totals_e2e.sh`.

## Sync Mode

- Foreground service, bind `0.0.0.0:8080`, PIN in memory, DNS-SD name `Ftracker` / `_http._tcp.`.
- Routes live in `core/network/SyncApi.kt`. JSON models in `SyncApiModels.kt`. Tests in `SyncApiTest.kt`.
- `POST /api/v1/transactions` creates a reviewed spend (`createManual`). Dashboard has no add-row UI yet.
- If `web/dist/index.html` exists, `copyDashboardAssets` packs it as classpath `dashboard/` and Ktor serves the SPA at `/`.
- Dashboard “pending review” ≠ Inbox. Inbox is unreviewed captures.

When you change a route or DTO, update `web/src/lib/api/` in the same change.

## Tests

| Kind | Command | What belongs there |
| --- | --- | --- |
| Unit | `./gradlew :app:testDebugUnitTest` | Parser, PIN, LWW API, money, metrics, tags, matcher, `AmountText` / `BudgetProgress` / `CategoryVisuals` |
| Instrumented | `./gradlew :app:connectedDebugAndroidTest` | Room DAO, migrations, inbox/account/budgets/rules layout inflate, `ComponentGalleryTest` (light and dark, font scale 1.3) |
| Debug gallery | `adb shell am start -n com.ftracker.mobile.debug/com.ftracker.mobile.gallery.ComponentGalleryActivity` | Every 2026 component with synthetic data. Not a Settings row. |
| Device UI | `docs/inbox_review_e2e.sh`, `THEME=light\|dark docs/home_totals_e2e.sh` | Inbox card/raw/keys/filters; Home period total rises on approve and stays put on discard or a possible duplicate |

Arrange-Act-Assert. Names: `inputX`, `actualX`, `expectedX`. Parser tests are the regression corpus — do not “clean up” fixtures.

## Do not

- Enable `allowBackup`.
- Add Compose, Hilt, a second Gradle module, or a remote backend.
- Auto-merge possible duplicates.
- Treat mark-paid as a bank payment.
- Parse from collapsed notification one-liners only — listener already prefers `EXTRA_BIG_TEXT` / lines / MessagingStyle.
- Hardcode colors in Kotlin or layouts.
