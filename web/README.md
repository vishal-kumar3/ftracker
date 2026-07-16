# Ftracker dashboard

Svelte 5 + Vite SPA that talks to the phone Sync Mode API. The phone remains the source of truth; this app is a dense local workspace for overview, review, ledger, cards, budgets, and rules.

Design intent lives in [design/web_dashboard.design.md](../design/web_dashboard.design.md). This README explains **how the renovated UI is implemented**.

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
- `npm test` — analytics, account setup, card metrics, money formatting
- `npm run check` — `svelte-check`

---

## Architecture

```text
ConnectForm ──connect──► App shell
                           │
                           ├─ hash router (router.ts)
                           ├─ ledger store (ledger.svelte.ts)
                           └─ views
                                Overview → cards + burn + charts + recent
                                Review   → pending categories (grouped by account)
                                Ledger   → search/filter + categorize/delete
                                Cards    → stack tiles + due timeline
                                Card     → same tile summary + activity/settings
                                Budgets  → browser-local category caps
                                Rules    → browser-local merchant → category
```

| Layer | Role | Primary files |
| --- | --- | --- |
| Shell | Nav, session, loading, titles | `src/App.svelte` |
| Tokens | Shared visual language | `src/app.css` |
| Router | Hash routes only | `src/lib/router.ts` |
| Store | Sync pull/push, toasts, deletes | `src/lib/store/ledger.svelte.ts` |
| Analytics | Spend, dues, card metrics | `src/lib/analytics/*` |
| Views | One screen each | `src/lib/components/*View.svelte` |

**Pagination and grids:** Long lists use client-side pagination (`src/lib/ui/paginate.ts` + `PaginationBar`): Ledger / card activity 25, Review 15 per account group, Due timeline 10 per group, Rules 20. Card/form/insight layouts use overflow-safe `.responsive-grid` (`minmax(min(100%, …), 1fr)`) so columns wrap instead of crowding or overflowing. Overview recent stays capped at 8.

---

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
  --font: "IBM Plex Sans", "Segoe UI", sans-serif;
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

Nav is grouped into **Work** (Overview, Review, Ledger) and **Manage** (Cards, Budgets, Rules). Review and Cards show badge counts from the ledger store.

```27:46:web/src/App.svelte
  const navGroups: NavGroup[] = [
    {
      id: "work",
      label: "Work",
      items: [
        { name: "overview", label: "Overview", href: hrefFor({ name: "overview" }) },
        { name: "review", label: "Review", href: hrefFor({ name: "review" }) },
        { name: "ledger", label: "Ledger", href: hrefFor({ name: "ledger" }) },
      ],
    },
    {
      id: "manage",
      label: "Manage",
      items: [
        { name: "cards", label: "Cards", href: hrefFor({ name: "cards" }) },
        { name: "budgets", label: "Budgets", href: hrefFor({ name: "budgets" }) },
        { name: "rules", label: "Rules", href: hrefFor({ name: "rules" }) },
      ],
    },
  ];
```

Shell behaviors worth knowing:

| Behavior | Implementation |
| --- | --- |
| Desktop sidebar | Sticky aside; content capped at `--content-max` |
| Mobile drawer | Top bar + slide-over nav + scrim; Escape / route change closes it |
| Body scroll lock | `document.body.style.overflow` while drawer open |
| Document title | `$effect` sets `Overview · Ftracker`, etc. |
| Refresh feedback | Thin top progress strip while `ledger.isLoading` |
| Skip link | `.skip-link` jumps to `#main-content` |

---

## Overview hierarchy

Overview answers “what happened / what needs a decision” before analytics. Order:

1. Month spend hero (vs budget when budgets exist)
2. Needs-approval CTA
3. Needs attention (dues + budget exceptions)
4. Card dashboard (`OverviewCards`)
5. Category burn table
6. Charts (side-by-side on wide screens)
7. Recent transactions → Ledger

```98:170:web/src/lib/components/OverviewView.svelte
<section>
  <PageHeader
    title="Overview"
    description="This month’s spend, cards, and anything that needs a decision."
  />

  <header class="hero panel">
    {#if budgetTotal > 0}
      <p class="label">This month’s spend vs budget</p>
      <p class="metric tabular">
        {formatInrMajor(spendThisMonth)} / {formatInrMajor(budgetTotal)}
      </p>
      <!-- ... -->
    {/if}
  </header>

  {#if needsApprovalCount > 0}
    <p class="setup-cta panel">
      <a href={hrefFor({ name: "cards" })}>
        {needsApprovalCount} new card{needsApprovalCount === 1 ? "" : "s"} need approval
      </a>
    </p>
  {/if}

  {#if dueAttentionCount > 0 || exceptions.length > 0}
    <section class="section-block exceptions panel">
      <h2 class="section-title">Needs attention</h2>
      <!-- dues + budget exceptions -->
    </section>
  {/if}

  <OverviewCards />

  <div class="section-block">
    <BurnTable {burns} />
  </div>

  <div class="section-block insights">
    <ChartPanel title="Category distribution" {takeaway} {spends} />
    <MonthlySpendChart series={monthSeries} takeaway={monthTakeaway} />
  </div>
```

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

## Ledger filtering

`FilterBar` is search-first: sticky while scrolling, result count, removable chips, Clear all, and `/` focuses search (ignored when focus is already in an input).

```97:114:web/src/lib/components/FilterBar.svelte
<div class="filters" role="search" aria-label="Ledger filters">
  <div class="primary">
    <label class="field search">
      <span class="sr-only">Search transactions</span>
      <input
        class="control"
        type="search"
        bind:this={searchInput}
        value={searchQuery}
        placeholder="Search merchant, reference, bank, or digits"
        oninput={(event) => onSearchQuery((event.currentTarget as HTMLInputElement).value)}
      />
    </label>
    <p class="count" aria-live="polite">
      {resultCount} result{resultCount === 1 ? "" : "s"}
      <span class="shortcut" title="Press / to focus search">/</span>
    </p>
  </div>
```

Ledger persists filters in `sessionStorage` for the tab, and drops a stale account id if that account disappears after sync:

```10:71:web/src/lib/components/LedgerView.svelte
  const FILTERS_KEY = "ftracker.ledger.filters";
  // ...
  $effect(() => {
    const payload: StoredFilters = {
      searchQuery,
      categoryFilter,
      monthFilter,
      accountFilter,
      uncategorizedOnly,
    };
    sessionStorage.setItem(FILTERS_KEY, JSON.stringify(payload));
  });

  $effect(() => {
    if (
      accountFilter !== "all" &&
      !ledger.activeAccounts.some((account) => account.id === accountFilter)
    ) {
      accountFilter = "all";
    }
  });
```

Empty states are contextual: active filters → **Clear filters**; no rows at all → **Refresh**.

Search matching lives in `src/lib/analytics/ledgerSearch.ts` (merchant, reference, bank code, last digits).

---

## Review

Pending uncategorized rows from approved cards are grouped by account so categorization work stays card-scoped. Apply merchant rules stays a header action. Empty state routes to Cards when setup is incomplete.

Browser-local merchant rules (`src/lib/rules/merchantRules.ts`) run on connect/refresh and from Review’s Apply action.

---

## Due timeline and payments

Cards / card detail use `DueTimeline`, backed by `buildDueTimeline` (Overdue / Due soon / Later / Paid). Mark paid calls `PUT /api/v1/statements/{id}/payment` on the phone — it records status only and does not pay banks.

Rows emphasize outstanding amount first, then date-only due metadata.

---

## Connect session

`ConnectForm` stores the last Sync URL in `localStorage` (`ftracker.sync.baseUrl`) so reconnects are faster. PIN is never persisted.

---

## Money and timestamps

| Helper | Use |
| --- | --- |
| `formatInrMajor` | Absolute ₹ display |
| `formatInrFromMinor` | Signed amount with type |
| `formatDateOnly` | Due / billed dates |
| `formatOccurredCompact` | List timestamps (omit year in current year) |
| `formatOccurredAt` | Full audit timestamp when needed |

Tabular numerals use `.tabular` / IBM Plex Mono.

---

## Tests

`npm test` covers pure logic that backs the UI:

- `aggregates` — spend / burn / projections
- `cardMetrics` — limit, usage, attention sort
- `dueTimeline` — grouping windows
- `ledgerSearch` — search needles
- `accountSetup` — needs-approval rules
- `format/money` — compact timestamps

UI structure is enforced by shared CSS + component reuse rather than snapshot tests.

---

## Product constraints (do not regress)

- Phone is source of truth; web never invents live bank balances.
- Mark paid / sync mutations must remain undoable or clearly labeled.
- Motion stays subtle; honor `prefers-reduced-motion`.
- Charts need takeaway text + table/list alternative.
- Color for income/expense/usage must pair with text or icon.
