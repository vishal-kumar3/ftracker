---
paths:
  - "web/**/*.ts"
  - "web/**/*.svelte"
  - "web/**/*.css"
---

# Web dashboard (Ftracker)

Follow `web/AGENTS.md`. This rule is conventions only.

- Svelte 5 runes (`$state`, `$derived`, `$effect`, `$props`). Hash router only (`lib/router.ts`).
- Views render; metrics/filters live in `lib/analytics/` and get Vitest coverage.
- Style with `src/app.css` custom properties per `design-tokens.mdc`. No new CSS framework.
- Mirror phone JSON in `lib/api/types.ts` + `syncClient.ts`. Never persist the PIN.
- Do not invent live bank balances. Mark-paid is local statement status.
- `localStorage` budgets/rules are a cache; connected Sync Mode uses phone Room.
- Category dropdowns use `catalogOptions(ledger.categories)` from `GET /api/v1/categories` (fallback: built-in `CATEGORIES`).

Example store: `web/src/lib/store/ledger.svelte.ts`
