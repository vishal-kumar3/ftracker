# Ftracker dashboard

Svelte 5 + Vite SPA that talks to the phone's Sync Mode API. The phone remains the source of truth. The web does everything the phone screens do; only these stay on the phone: notification access, battery settings, Sync start/stop/PIN, theme, and the Inbox layout preference.

Design: [docs/design-tokens.md](../docs/design-tokens.md), [.claude/rules/design-tokens.md](../.claude/rules/design-tokens.md), and the [Figma file](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD). Conventions and layout: [AGENTS.md](AGENTS.md). API: [mobile/docs/local_sync.md](../mobile/docs/local_sync.md).

## Dev

```bash
cd web
npm install
# optional: point the Vite proxy at the phone
# echo 'VITE_SYNC_ORIGIN=http://192.168.1.20:8080' > .env.local
npm run dev
```

Open `http://localhost:5173` and enter the phone Sync URL + PIN. Same-origin: after `npm run build` and an Android assemble (which copies `web/dist`), open `http://PHONE_IP:8080/` while Sync Mode is running.

| Script | Does |
| --- | --- |
| `npm run dev` | Vite on `:5173` (CORS allowed on the phone) |
| `npm run build` | Writes `dist/`, packaged into the APK |
| `npm test` | Vitest: analytics, parsers, write actions, parity fixtures |
| `npm run check` | `svelte-check` |

## Screens

| Screen | What it does |
| --- | --- |
| Home | Next card bill, needs you, what changed, this month by category, recent |
| Inbox | Card review and list; approve, discard, edit, undo; possible duplicates (the matching row is shown; "Two spends" or "Same spend"); name a UPI ID, or "This is me"; new category; teach unreadable alerts ("Approve and remember"); bulk actions; `?` lists shortcuts. The rail and tab badge shows how many wait |
| Add a spend | Spent, received (friend paid back, refund, income) or moved between own accounts; date, channel, note, tags |
| Spends | Day-grouped list, search and filters, edit panel, bulk category / kind of money / delete with Undo, needs-a-category queue ("Remember this merchant" saves a rule on the phone) |
| Month | Period, comparison and account scope (Compare); category and merchant causes, insights with corrections, running total, card cycles; budgets; the "adds up" bridge |
| Accounts | Cards and banks, approve, edit, merge, bills and payments, reward points, account activity (open a row to edit or delete) |
| Import | Statement PDF parsed in the browser |
| Organise | Budgets (with usual spend), rules, categories, merchants |
| Settings | Auto-file and bill reminders, CSV export (masked or full) and import, disconnect |

## How writes work

- Every change to an existing row names the version it was made from (`expectedUpdatedAtEpochMs`, added by `send` in `api/syncClient.ts`). If the phone's row moved on, the phone answers 409, the web reloads, and nothing is overwritten unless the user picks **Save mine**.
- An open edit form refills when its row changes.
- Page shortcuts do nothing while a modal panel or dialog is open.
- Bulk "kind of money" touches only rows of the matching type, so refunds keep their tag.

## Month and comparison

Month follows a saved choice (`localStorage` `ftracker.overview.spendChoice`, never synced): scope (all with cash, one account, or several), period (month, last 30 days, card cycle, custom), comparison (previous, last year, average of 3, custom), same days so far, and hide investments. A month opened by URL (`#/ledger/month/2026-10`) replaces the period only. Numbers match the phone for the same choice (`analytics/spendComparison.fixture.json`). Budgets are monthly and count every account. Category causes are gross, merchant causes net.

## Spend rules

Reviewed debits, minus reviewed refund, cashback and split-payback credits. Own transfers, card bill payments and possible duplicates are left out. See `analytics/aggregates.ts` (`spendKindOf`) and the parity fixtures shared with Kotlin.

## Accounts, bills and rewards

- Available / utilization prefer the latest `availableBalanceMinor`; otherwise the formula in `analytics/cardMetrics.ts`. No invented bank balances.
- Payments record status on the phone only; nothing pays a bank. Writes go through `lib/accounts/accountActions.ts`.
- Rewards are records the user enters or a statement printed. The return rate, costs and periods are in `cardMetrics.ts` (`cardRewards`, `combineRewards`, `rewardsPeriod`, `statementCost`) and mirror the phone's `RewardsSummary`; both read `analytics/rewards.fixture.json`. Points without a value per point are left out of the rate and said so.
- The Import page sends a card statement's rewards only when it goes into a credit card and both period dates were read.

## Connect session

`ConnectView` keeps the last Sync URL in `localStorage` (`ftracker.sync.baseUrl`). The PIN is never persisted. One notice per failure: wrong PIN, locked for 30 s, phone unreachable, sharing stopped.

## Product constraints

- Phone is the source of truth.
- Reversible changes offer Undo; irreversible ones (clear Inbox, full export) confirm first.
- Charts need a text takeaway and a table or list alternative. Color is never the only signal.
- Motion stays subtle; honor `prefers-reduced-motion`.
