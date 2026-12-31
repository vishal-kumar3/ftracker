# Ftracker dashboard

Svelte 5 + Vite SPA that talks to the phone Sync Mode API. The phone remains the source of truth; this app is a dense local workspace for overview, review, ledger, cards, budgets, and rules.

Design: [docs/design-tokens.md](../docs/design-tokens.md), [.cursor/rules/design-tokens.mdc](../.cursor/rules/design-tokens.mdc), and the [Figma file](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD). Plan vs shipped (including dashboard-only budgets/rules and import coverage) is [docs/canvases/plan-implementation-gaps.canvas.tsx](../docs/canvases/plan-implementation-gaps.canvas.tsx). This README explains **how the renovated UI is implemented**.

## Dev

```bash
cd web
npm install
# optional: point the Vite proxy at the phone
# echo 'VITE_SYNC_ORIGIN=http://192.168.1.20:8080' > .env.local
npm run dev
```

Open `http://localhost:5173`, enter the phone Sync URL + PIN.

Same-origin (after `npm run build` and an Android assemble that copies `web/dist`): open `http://PHONE_IP:8080/` while Sync Mode is running.

## Scripts

- `npm run dev` — Vite on `:5173` (CORS allowed on the phone)
- `npm run build` — output to `dist/` (packaged into the Android APK)
- `npm test` — analytics, account setup, card metrics, money, category catalog fallback
- `npm run check` — `svelte-check`

---

## Spend semantics

Overview metrics use the phone's ledger rules: reviewed debit spend excludes repayment, bill-payment, and `isPossibleDuplicate` rows; refund and cashback credits offset spend. Possible duplicates are also excluded from category burns, budgets, top merchants, and the six-month chart until the user approves one as a new spend, which clears `isPossibleDuplicate`. The Overview reports the count and amount excluded. The Overview comparison card ("₹X more than {period}", top 3 category and merchant causes, day counts and per-day when lengths differ, "Counts reviewed spends only") has its own account, period, and comparison pickers, saved in `localStorage` (`ftracker.overview.spendChoice`) and never synced from the phone. It defaults to all accounts (Combined scope); picking one account filters rows by `accountId`. **Several accounts** checkboxes pick a selected set of two or more approved accounts; the boxes always mirror the current scope (one ticked for a one-account scope, none for all accounts). Combined still includes cash and unapproved-account rows; Selected keeps only those accounts and drops cash. Selected defaults to this calendar month (no mixed card cycles). A credit card with a known statement day (`analytics/cardCycles.ts` `statementDayOf`: user-set day, else the latest statement date) adds This cycle / Last cycle and defaults to This cycle. In Combined scope it also lists each card's current cycle (spend so far, days left, and the last bill only when a statement exists); cards with no statement day get a note to set it on the phone. A "What changed" list above the bridge shows up to 5 insights (change with its top merchant, one-offs, a budget category over or ahead of pace in Combined scope, the first overdue or due-soon card bill in scope, new habits, an upcoming recurring merchant), each expanding to its transactions with a category picker and a correction button (a recurring insight also offers "Not recurring", which tags the newest of its rows `not_recurring` so the merchant stops showing as recurring; both use the store's Undo toast); a card bill links to card detail instead. Budget pace uses the same budgets as the Overview burn table (prorated by days ÷ 30 outside a calendar month): the browser copy, refreshed from the phone on every connect and Refresh (`store/organise.svelte.ts`). Overview and Home read that cache when they mount, so an open screen can lag until it is reopened. Category causes are gross, merchant causes net, and the numbers match the phone for the same choice (shared fixture `src/lib/analytics/spendComparison.fixture.json`). Category shares use positive spend buckets so they sum to 100%, while a negative budget remainder is displayed as an amount **over**.

## Architecture

```text
ConnectView ──connect──► App shell (rail / top bar + tabs)
                           │
                           ├─ hash router (router.ts) + canonicalizeLocation()
                           ├─ ledger store (ledger.svelte.ts) — rows, accounts, statements, categories
                           └─ views (one per route)
                                Home (HomeView)     → next bill, needs you, what changed, month bars, recent
                                Inbox (InboxView)   → phone Inbox: card review, list, approve/discard/undo, duplicates, unreadable alerts (components/inbox/, lib/inbox/)
                                Spends (LedgerView) → day-grouped list, filters, edit panel with Undo delete, bulk actions, needs-a-category queue
                                Month (MonthView)   → what changed, budgets, adds up, compare (lib/analytics/monthReport.ts)
                                Accounts (CardsView) → card art grid (amount due, status), needs approval, archived, coming up (mark paid)
                                Card / bank (CardDetailView) → card art and one amount; Spends / Payments / Card tabs (bank: Spends / In and out / Account); panels and tabs in `components/accounts/`
                                Organise (OrganiseView) → Budgets, Rules, Categories, Merchants
                                Merchant (MerchantView) → one payee and its spends
                                Settings (SettingsView) → auto-file and bill reminder switches (saved on the phone), links to Budgets/Rules/Merchants, CSV export (masked or full, plus card bills) and CSV import (confirm first), phone-only notes, Disconnect
```

| Layer | Role | Primary files |
| --- | --- | --- |
| Shell | Nav, session, loading, titles | `src/App.svelte` |
| Tokens | Shared visual language | `src/app.css` |
| Router | Hash routes only | `src/lib/router.ts` |
| Store | Sync pull/push, category catalog, toasts, deletes | `src/lib/store/ledger.svelte.ts` |
| Analytics | Spend, dues, card metrics | `src/lib/analytics/*` |
| Views | One screen each | `src/lib/components/*View.svelte` |

**Pagination and grids:** Long lists use client-side pagination (`src/lib/ui/paginate.ts` + `PaginationBar`): Ledger / card activity 25, Review 15 per account group, Due timeline 10 per group, Rules 20. Card/form/insight layouts use overflow-safe `.responsive-grid` (`minmax(min(100%, …), 1fr)`) so columns wrap instead of crowding or overflowing. Overview recent stays capped at 8.

---

## Redesign components (`ds/`)

`src/lib/components/ds/` is the 2026 component set (button, amount, transaction row, triage card, account tile, budget bar, toast, and the rest). It uses `app.css` tokens and `--comp-*` sizes only. Existing screens do not import it yet.

`gallery.html` is a Vite-only page (`npm run dev`, then `/gallery.html`) with synthetic rows such as Zomato and AXIS ••1234. It is not emitted into `dist/`, so the phone never serves it.

## Shared design system

All screens share tokens and primitives from `app.css` so headers, panels, buttons, and tables do not invent one-off styling.

```1:25:web/src/app.css
:root {
  --brand-primary: #315c72;
  --brand-on-primary: #ffffff;
  --brand-secondary: #52616a;
  --brand-surface: #f4f7f8;
  --brand-on-surface: #191c1e;
  --brand-surface-elevated: #ffffff;
  --brand-surface-variant: #dce4e8;
  --brand-on-surface-variant: #40484d;
  --space: 8px;
  --radius: 6px;
  --nav-width: 14rem;
  --content-max: 72rem;
  --page-pad-x: calc(var(--space) * 4);
  --page-pad-y: calc(var(--space) * 3);
  --font: "Geist", "Segoe UI", sans-serif;
  --font-mono: "IBM Plex Mono", ui-monospace, monospace;
  --border: color-mix(in srgb, var(--brand-on-surface) 12%, transparent);
  --border-strong: color-mix(in srgb, var(--brand-on-surface) 22%, transparent);
  --danger: #8c1d18;
  --warning: #8a5a00;
  --success: #1b5e20;
  --ease: 160ms ease;
  --shadow-soft: 0 1px 0 color-mix(in srgb, var(--brand-on-surface) 6%, transparent);
}
```

**Why this shape**

- Surface / elevated / variant create a 3-tier luminance stack without decorative cards everywhere.
- `--ease` (~160ms) is the only intentional motion budget; `prefers-reduced-motion` collapses transitions.
- Shared classes: `.page`, `.page-header`, `.panel`, `.field`, `.control`, `.btn-*`, `.chip`, `.data-table`, `.section-title`.

Page titles use one small component so every view has the same hierarchy:

```1:25:web/src/lib/components/PageHeader.svelte
<script lang="ts">
  import type { Snippet } from "svelte";

  type Props = {
    title: string;
    description?: string;
    actions?: Snippet;
  };

  let { title, description, actions }: Props = $props();
</script>

<header class="page-header">
  <div class="copy">
    <h1>{title}</h1>
    {#if description}
      <p class="desc">{description}</p>
    {/if}
  </div>
  {#if actions}
    <div class="actions">
      {@render actions()}
    </div>
  {/if}
</header>
```

---

## Shell and navigation

Routes are hash-based so the SPA works from the phone’s Sync Mode HTTP server without a history API server.

```1:35:web/src/lib/router.ts
export type Route =
  | { name: "overview" }
  | { name: "review" }
  | { name: "ledger" }
  | { name: "cards" }
  | { name: "card"; accountId: string }
  | { name: "budgets" }
  | { name: "rules" };

export function parseHash(hash: string): Route {
  const raw: string = hash.replace(/^#\/?/, "").replace(/\/$/, "");
  const parts: string[] = raw === "" ? [] : raw.split("/");
  if (parts.length === 0 || parts[0] === "overview") {
    return { name: "overview" };
  }
  if (parts[0] === "review") {
    return { name: "review" };
  }
  if (parts[0] === "ledger") {
    return { name: "ledger" };
  }
  // ...
```

The shell is a left **rail** from 900px up (Home, Inbox, Spends, Accounts, Organise, Settings, Add a spend, and a phone status box with Refresh and Disconnect). Below 900px it becomes a top bar plus bottom tabs (Home, Inbox, Spends, Accounts, round add button). `sectionFor(route)` in `router.ts` decides which item is active. Add a spend is `shellUi.openAddSpend()` and opens `AddSpendPanel`, which posts through `ledger.addSpend`.

Shell behaviors worth knowing:

| Behavior | Implementation |
| --- | --- |
| Desktop rail | Sticky 232px rail; content in the page grid |
| Narrow shell | Sticky top bar (sync time, Organise, Settings) and bottom tabs under 900px |
| Side panel and dialog | `ds/SidePanel` (440px, docked or modal) and `ds/Dialog` (480px); Escape closes; focus trapped when modal and returned to the opener |
| Undo and errors | `ds/UndoBar` at bottom centre, 5 s hold; `ledger.toast` drives it, so "Save mine" and delete Undo use the same bar |
| Document title | `$effect` sets `Overview · Ftracker`, etc. |
| Refresh feedback | Thin top progress strip while `ledger.isLoading` |
| Skip link | `.skip-link` jumps to `#main-content` |

---

## Overview hierarchy

Overview answers “what happened / what needs a decision” before analytics. Filters are shared with Ledger (same tab). Order:

1. Shared `FilterBar` (accounts, date range / month preset, merchants, category, search)
2. `PeriodSummary` — debit / credit / net totals, prior-period compare, top merchants
3. Period spend hero (vs budget when the range is the current calendar month)
4. Needs-approval CTA
5. Needs attention (dues + budget exceptions)
6. Card dashboard (`OverviewCards`, scoped to selected accounts when any are chosen)
7. Category burn table (scoped to filtered accounts + period)
8. Charts (6-month trend uses the filtered account/merchant set)
9. Matching transactions → Ledger

Default with no dates selected: current calendar month. Choosing From/To (or a month preset) drives totals and the equal-length prior-period comparison.

Charts always ship a text takeaway plus an accessible `.data-table` alternative (finance UI rule: charts answer one question and are not color-only).

---

## Card metrics and tiles

Card limit / usage / billing is computed once in analytics, then rendered by a shared tile on Overview, Cards, and Card detail (`asLink={false}` on detail).

**Usage / available:** prefer the latest non-deleted txn `availableBalanceMinor` when present; otherwise `used = max(open-statement outstanding, max(0, net DEBIT − CREDIT))`, then `available = max(0, limit − used)`. Outstanding on the tile stays the statement bill (`totalDue − paid`), not the running balance.

```4:14:web/src/lib/analytics/cardMetrics.ts
export type CardStackRow = {
  account: SyncAccount;
  outstandingMinor: number | null;
  availableMinor: number | null;
  utilizationPct: number | null;
  nextDueEpochMs: number | null;
  nextDueStatus: string | null;
  statementDateEpochMs: number | null;
  spendMtdMinor: number;
  estimatedRewardsMtdMinor: number;
};
```

Overview sorts cards by attention so overdue / high utilization appear first:

```153:180:web/src/lib/analytics/cardMetrics.ts
/** Overdue / high usage first so Overview surfaces decisions before quiet cards. */
export function compareCardAttention(a: CardStackRow, b: CardStackRow): number {
  const rank = (row: CardStackRow): number => {
    if (row.nextDueStatus === "OVERDUE") {
      return 0;
    }
    if (row.utilizationPct !== null && row.utilizationPct >= 90) {
      return 1;
    }
    if (row.nextDueStatus === "OPEN" || row.nextDueStatus === "PARTIAL") {
      return 2;
    }
    if (row.utilizationPct !== null && row.utilizationPct >= 70) {
      return 3;
    }
    return 4;
  };
  // then earlier due date, then display name
```

The tile surfaces the fields users asked for on Overview: ending digits, limit, outstanding, available, usage %, MTD spend, billed date, due date:

```49:97:web/src/lib/components/CardStackTile.svelte
  <dl class="metrics">
    {#if isCredit && row.account.creditLimitMinor !== null}
      <div>
        <dt>Limit</dt>
        <dd class="tabular">{formatInrMajor(row.account.creditLimitMinor)}</dd>
      </div>
    {/if}
    {#if row.outstandingMinor !== null}
      <div>
        <dt>Outstanding</dt>
        <dd class="tabular">{formatInrMajor(row.outstandingMinor)}</dd>
      </div>
    {/if}
    <!-- Available, Usage %, Spend MTD, Billed, Due -->
  </dl>
```

Utilization color is paired with the numeric percent (never color alone). Thresholds: warn ≥ 70%, over ≥ 90%.

On Cards, stack comes **before** the due timeline so limit/usage remains the primary glance; dues are the next action surface.

---

## Dashboard / Ledger filtering

`FilterBar` is shared by Overview and Ledger (`src/lib/store/dashboardFilters.svelte.ts`, key `ftracker.dashboard.filters`). Search-first: sticky while scrolling, result count, removable chips, Clear all, and `/` focuses search.

| Control | Behavior |
| --- | --- |
| Search | Merchant, reference, bank, digits, and `descriptionRaw` |
| Month preset | Writes From/To for that calendar month (or clears for custom/all) |
| From / To | Inclusive calendar days; empty side is open-ended |
| Accounts | Multi-select checkboxes (empty = all) |
| Merchants / names | Multi-select from distinct ledger merchant names |
| Category | Single select from the phone catalog (`catalogOptions(ledger.categories)`; custom categories show their emoji before the label), or Uncategorized only |

Pure helpers live in `src/lib/analytics/dashboardFilters.ts` (`applyDashboardFilters`, `sumPeriodTotals`, `topMerchantsByDebit`, `previousEqualRange`). Legacy `ftracker.ledger.filters` shapes (single `accountFilter` / `monthFilter`) are migrated on read.

Ledger also shows `PeriodSummary` for the filtered set. Rows expand **Raw notification / statement** when `descriptionRaw` is present (requires a phone build that syncs the field).

Empty states are contextual: active filters → **Clear filters**; no rows at all → **Refresh**.

---

## Review

Pending uncategorized rows from approved cards are grouped by account so categorization work stays card-scoped. Pickers use the synced catalog (`GET /api/v1/categories`). Organise → Categories adds, renames, sets an emoji on, and deletes custom categories (`PUT /api/v1/categories`, replace-all as on the phone); built-ins can only be renamed. Apply merchant rules stays a header action. Empty state routes to Cards when setup is incomplete.

Merchant rules (`src/lib/rules/merchantRules.ts`) run on connect/refresh and from Review’s Apply action. When Sync is connected, phone Room is the source of truth; `localStorage` is a cache.

---

## Due timeline and payments

Accounts shows a Coming up list from `buildDueTimeline` (Overdue / Due soon / Later). Mark paid calls `POST /api/v1/statements/{id}/mark-paid`; Record payment (full or part) calls `record-payment`; Undo calls `restore-payment` with the phone's `previous`; Mark unpaid again calls `reopen` and Undo replays the part payments it removed. The phone records status only and does not pay banks. Writes go through `lib/accounts/accountActions.ts`: a 409 reloads and never overwrites the phone's newer copy.

Rows emphasize outstanding amount first, then date-only due metadata.

## Rewards

The card's Card tab has **Reward points** (`components/accounts/PointsSection.svelte`). Its period is this card cycle when the statement day is known ("Rewards · this cycle 5 Nov–4 Dec"), otherwise the IST calendar month ("Rewards · this month"). It shows an estimated return rate (cashback credits + earned points × value per point, over eligible spend from `spendKindOf`), earned / redeemed / expired points in the period, and the points balance (latest statement-balance snapshot plus later entries). Points without a value per point are left out of the rate and said so. Users can set the value per point (rupees, up to 3 decimals; blank clears), add an entry (Earned / Redeemed / Expired / Statement balance), and delete one with Undo (no confirm). A future date is refused; a statement balance may be 0 points. Cards lists one combined line for the IST month across live approved credit cards; points are never summed across cards.

When the card has an imported statement, the section also shows a **Last statement** line for the latest one: the cost of the card (interest + fees + GST that the statement prints) beside what it gave back (statement cashback + points earned × value per point), each part saying "Not shown" when Ftracker did not find it on the statement (some fee lines are not read yet, so the cost may be higher). The statement cashback here is separate from the return rate above, which counts cashback rows, so nothing is counted twice. The Import page sends a card statement's rewards with the import only when it goes into a credit card and both period dates were read (`rewardsToSave`), so these figures are saved on the phone and points earned become one Earned entry; the preview says whether they will be saved.

Math lives in `analytics/cardMetrics.ts` (`cardRewards`, `combineRewards`, `rewardsPeriod`, `combinedRewardsThisMonth`, `statementCost`, `latestStatementSummary`) and mirrors the phone's `RewardsSummary` and `StatementSummaries`; both read `analytics/rewards.fixture.json`.

Endpoints (PIN-guarded): `GET /api/v1/rewards?afterUpdatedAtEpochMs=0` (includes tombstones; 404 on older phones reads as none), `GET /api/v1/rewards/statements` (saved statement summaries; 404 reads as none), `POST /api/v1/rewards`, `DELETE /api/v1/rewards/{id}`, `PUT /api/v1/rewards/value/{accountId}` (`{ pointValueMilliRupees }`, ₹0.25 = 250, null clears). Accounts carry `pointValueMilliRupees`. These are records the user enters; Ftracker does not read a bank's points balance.

---

## Connect session

`ConnectView` stores the last Sync URL in `localStorage` (`ftracker.sync.baseUrl`) so reconnects are faster. PIN is never persisted. Connect shows one notice per `ledger.failure` kind: wrong PIN, locked for 30 s (the button shows the time it unlocks), phone unreachable, and sharing stopped on the phone.

---

## Money and timestamps

| Helper | Use |
| --- | --- |
| `formatInrMajor` | Absolute ₹ display |
| `formatInrFromMinor` | Signed amount with type |
| `formatDateOnly` | Due / billed dates |
| `formatOccurredCompact` | List timestamps (omit year in current year) |
| `formatOccurredAt` | Full audit timestamp when needed |

Tabular numerals use `.tabular` (Geist, `tabular-nums`).

---

## Tests

`npm test` covers pure logic that backs the UI:

- `aggregates` — spend / burn / projections
- `cardMetrics` — limit, usage, attention sort
- `dueTimeline` — grouping windows
- `ledgerSearch` — search needles
- `accountSetup` — needs-approval rules
- `format/money` — compact timestamps
- `categories` — `catalogOptions` fallback to built-in ids when the phone catalog is empty; custom emoji prefixes labels (`labelCategory`)

UI structure is enforced by shared CSS + component reuse rather than snapshot tests.

---

## Product constraints (do not regress)

- Phone is source of truth; web never invents live bank balances.
- Category dropdowns use the phone catalog (`GET /api/v1/categories`); do not add a dashboard create-category UI.
- Mark paid / sync mutations must remain undoable or clearly labeled.
- Motion stays subtle; honor `prefers-reduced-motion`.
- Charts need takeaway text + table/list alternative.
- Color for income/expense/usage must pair with text or icon.
