# Web dashboard (`web/`)

Svelte 5 + Vite + TypeScript SPA. It talks only to the phone Sync Mode API. The phone remains the source of truth. This app is a dense local workspace, not a second database.

Human docs: `README.md` (implementation). Design: `../docs/design-tokens.md`, `../.cursor/rules/design-tokens.mdc`, and the Figma file https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD. Completeness vs plan: `../docs/canvases/plan-implementation-gaps.canvas.tsx` (import coverage, Sync SPA). Phone UX that still forces the laptop: `../docs/canvases/real-user-ux-audit.canvas.tsx`. Open the matching audit before feature work. After e2e is green and every bug found in testing is fixed, update `README.md` / this file plus those canvases.

## Layout

```text
src/
  App.svelte                 # shell (rail, top bar, bottom tabs), hash nav, connect gate
  app.css                    # --p-/--c- (parity with mobile) + --v3- (web shell) tokens, Geist @font-face
  lib/
    router.ts                # hash routes only; legacy hashes map to today's screens
    api/                     # syncClient.ts + types.ts (mirror phone JSON)
    store/ledger.svelte.ts   # session, failure kind, pull/push, toasts, delayed delete, addSpend
    store/shellUi.svelte.ts  # app-wide UI state (Add a spend panel open)
    store/dashboardFilters.svelte.ts
    store/spendChoice.svelte.ts   # Overview comparison choice (localStorage, never synced)
    analytics/               # pure spend / card / filter / search / Home helpers (homeSummary.ts)
    statements/              # in-browser PDF/text parsers (no bytes to phone)
    components/ds/           # v3 design system: PageHeader, SpendRow, SidePanel, Dialog, UndoBar, Chip, Segmented, Select, EmptyState, ProgressBar, Skeleton, focusTrap; plus Button, Field, Switch, BudgetBar, Icon
    components/AppRail.svelte, AppTabs.svelte, AddSpendPanel.svelte, ConnectView.svelte
    components/*View.svelte  # one per route (see Routes); HomeView is the Home screen
    format/money.ts, format/parseAmount.ts
    categories.ts            # built-in ids; catalogOptions() prefers phone GET /categories
    budgets/  rules/         # localStorage cache; persist to phone when connected
  gallery/                   # dev-only gallery; web/gallery.html, not in vite build
```

## Routes

Hash-only so the SPA works from the phone’s Ktor static server (no History API):

`overview` (Home) · `inbox` (`review` redirects) · `ledger` · `ledger/month/:yyyy-mm` · `import` · `cards` · `cards/:accountId` · `organise` (`budgets` · `rules` · `categories` · `merchants` · `merchants/:id`) · `settings`

Legacy hashes still work and are rewritten in place (no history entry): `review` → `inbox`, `budgets` / `rules` → `organise/…`, `counterparties[/:id]` → `organise/merchants[/:id]`. `canonicalizeLocation()` does the rewrite.

Shell: at 900px and wider a left **rail** (Home, Inbox, Spends, Accounts, Organise, Settings, Add a spend, phone status with Refresh and Disconnect). Narrower, a sticky top bar (sync time, Organise, Settings) and bottom tabs (Home, Inbox, Spends, Accounts, round add button). `sectionFor(route)` picks the highlighted item. Each route renders one view file, so a screen owner edits only that file: `HomeView` (overview), `InboxView` (card review and list, `components/inbox/`, state in `lib/inbox/inbox.svelte.ts`), `LedgerView` (Spends: day-grouped list, filters, side panel edit, bulk actions, needs-a-category queue; helpers in `components/spends/` and `lib/spends/`), `MonthView` (follows the saved period/comparison/scope: what changed, budgets, adds up; `components/month/`, running total in `lib/analytics/monthReport.ts`), `ImportView`, `CardsView`, `CardDetailView`, `OrganiseView` (tabs over `BudgetsView`, `RulesView`, `CategoriesView`, `CounterpartiesView`), `MerchantView`, `SettingsView`.

## Svelte / TS conventions

- Svelte 5 runes: `$state`, `$derived`, `$effect`, `$props()`. No Svelte 4 stores for new UI state.
- Explicit types on variables, parameters, and returns. No `any`.
- Views render; they do not invent metrics. Put spend/due/utilization/filter math in `lib/analytics/` (or the existing domain helper) and unit-test it with Vitest.
- Overview spend, category, budget, merchant, and chart totals exclude Sync rows marked `isPossibleDuplicate`; older payloads without the field are treated as not duplicates.
- Reuse `app.css` classes (`.page`, `.panel`, `.btn-*`, `.chip`, `.data-table`, `.control`) and the `--p-` / `--c-` tokens. Do not add a CSS framework.
- Page titles go through `PageHeader.svelte`.
- Long lists: `lib/ui/paginate.ts` + `PaginationBar` (ledger 25, review 15/group, dues 10/group, rules 20).
- Money: `formatInrMajor` / `formatInrFromMinor`; Home and the v3 shell show whole rupees with `formatInrWhole`. Tabular numerals via `.tabular` (Geist, `tabular-nums`).
- New UI uses `components/ds/`. Style with tokens and `--comp-*` only. The gallery is dev-only at `/gallery.html` and is not part of `npm run build`. `ds/ds.test.ts` smoke-renders Amount and Switch with `svelte/server`. The BudgetBar over-state test compiles that component (`svelte/compiler`, `css: "external"`) and rejects a background rule on a bare `.over` selector; the rendered fill span must use `fill-over`.

Overview comparison: `analytics/spendComparison.ts` mirrors the phone engine (`SpendComparison.compare`) and `analytics/spendChoice.ts` holds the persisted choice (Combined, one account, or a selected set of two or more approved accounts; `localStorage`, never synced from the phone); both are checked against `analytics/spendComparison.fixture.json`, which the Kotlin `SpendComparisonParityTest` also reads. Combined includes cash and unapproved-account rows; Selected keeps only those accounts. Selected defaults to the calendar month. Cause rows are gross by category and net by merchant, unlike `sumSpendByCategory`. `analytics/insightStrip.ts` (`pickInsights`) feeds `components/month/InsightStrip.svelte` (change, one-off, budget pace in Combined scope, card due, new habit, upcoming recurring; at most 5; budgets, statements, accounts, and the scope come in through `InsightContext`) and is checked against the fixture's `insights` section (a merchant with a `not_recurring` row is never recurring; `notRecurringTarget` picks the row to tag); change it with the phone's `InsightStrip` together. Change rules on both platforms together and run `npm test` under `TZ=UTC` and `TZ=America/Los_Angeles`.

Canonical store: `src/lib/store/ledger.svelte.ts`. Canonical API types: `src/lib/api/types.ts` — keep in lockstep with `mobile/.../SyncApiModels.kt`.

## Connect and session

- `ConnectView` stores last Sync URL in `localStorage` key `ftracker.sync.baseUrl`. **Never persist the PIN.** The 4 PIN boxes live only in component state.
- `ledger.failure` classifies why the session is not connected: `wrong-pin`, `locked` (+ `lockedUntilEpochMs`, 30 s), `unreachable` (network `TypeError`), `session-ended` (401/429 during a live session), `other`. Connect shows a notice per kind.
- Same-origin (APK): default base URL is `window.location.origin` when the port is not `5173`.
- Vite dev: user pastes `http://PHONE_IP:8080` + PIN. CORS on the phone allows `:5173`. Optional proxy: `VITE_SYNC_ORIGIN`.

## Source of truth

- Ledger, accounts, statements: pulled from the phone. Mutations use LWW timestamps from `Date.now()` and must handle `409`.
- New spends: the Add a spend panel (`lib/spends/newSpend.ts` mirrors the phone's Add form) → `POST /api/v1/transactions`.
- Parity: the web does everything the phone screens do (except notification access, battery, Sync start/stop/PIN, theme, Inbox layout preference). Add the web side when the phone gains an action.
- Writes to an existing row go through `send` in `syncClient.ts`: pass the `updatedAtEpochMs` you **read** (never a new stamp); it becomes `expectedUpdatedAtEpochMs`. Never retry a 409.
- Page-level key handlers use `shortcutBlocked` (`components/spends/keyboard.ts`) so they stay quiet behind modals.
- Deletes: delayed (~5s) with undo in the store — keep that behavior.
- Budgets and merchant rules: the phone can edit them in Settings without Sync. `localStorage` is a cache. When a Sync session exists, **phone Room wins**; empty phone + existing local keys migrate once (`BudgetsView` / `RulesView`). Do not add a second competing schema.
- Category pickers, filters, rules, and budget dropdowns use the phone catalog from `GET /api/v1/categories` (fallback: hardcoded `CATEGORIES` if the route is missing).
- “Needs a category” (Spends) = approved-account rows with `categoryId == null`. The web Inbox screen is the phone Inbox (unreviewed candidates).
- Available / utilization: prefer latest txn `availableBalanceMinor` when present; otherwise the formula in `lib/analytics/cardMetrics.ts`. Do not invent live bank balances.
- Mark paid → `PUT /api/v1/statements/{id}/payment`. Status only.

## Statement import

1. User picks a PDF on `#/import`.
2. `pdf_text.ts` unlocks in-browser (password default = filename stem).
3. `statements/registry.ts` — first matching parser wins (HDFC CC, slice CC, SBI savings).
4. POST parsed rows only. Phone tags unmatched lines `statement_only`.

Add a bank by: redacted fixture under `statement_examples/` + `*.test.ts` + parser module + registry entry. Supported import bank codes on the phone today: `SBI`, `HDFC`, `SLICE`. Card parsers also fill `ParsedBankStatement.rewards` (cashback, points earned, interest, fees, GST; null = not printed), shown on the Import preview only.

## Tests and commands

```bash
npm test          # vitest — analytics, parsers, money, tags, setup
npm run check     # svelte-check
npm run build     # writes dist/; mobile copyDashboardAssets packs it
```

Do not add snapshot tests for layout. Shared CSS + component reuse is the UI contract.

## Do not

- Introduce React, a CSS framework, or a client-side database as SoT.
- Persist PINs or raw PDF bytes on the phone.
- Encode income/expense/usage with color alone.
- Ignore `prefers-reduced-motion` (motion uses `--motion-duration-*` / `--motion-ease-*` / `--ease`; reduced motion zeroes the durations).
- Change Sync JSON here without the matching Kotlin DTO and unit test.
