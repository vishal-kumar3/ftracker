# Feature: credit utilization awareness (default 30%)

Status: shipped (U6) · phone edit, web read-only mirror  
Audience: product + implementers  
Related screens: Accounts (M5), card detail, optional Settings

## Why

Indian credit-card users often hear that keeping **utilization under ~30% of the limit** is kinder to a credit score. ftracker already shows spend against a card limit on account tiles. It does not yet call out a **user-chosen utilization target**, so people only notice when they are already over budget or overdue.

This feature makes the target visible and editable **per card**, without pretending ftracker is a bureau or that 30% is a hard rule.

## What we are not claiming

- We do not score the user or talk to any credit bureau.
- We do not block spends or auto-pay.
- 30% is a **default tip**, not financial advice. Copy must stay careful (“can affect”, not “will hurt your score”).

## Behaviour

### Default

- Every **credit card** account starts with a utilization target of **30%** of its limit (when a limit is set).
- Cards with **no limit** (“Needs limit”) skip the utilization cue until a limit exists.
- Debit / cash / UPI-only accounts are out of scope.

### Per-card override

- On card detail (or an edit sheet), the user can set the target to any integer **1–100%** (or clear it to “off”).
- Changing the target does not change budgets, Inbox rules, or dues dates.
- Sync Mode: the phone remains source of truth; the web dashboard mirrors the stored target when connected.

### How it shows up

1. **Account tile** — when used/limit ≥ target, show a quiet warning cue (e.g. status pill or caption: “Above your 30% target”) alongside existing Due soon / Overdue / Paid pills. Do not replace overdue.
2. **Card detail** — a short row: “Utilization target · 30%” with used ₹, limit ₹, and % used. Tap → edit target.
3. **Optional home / Needs you** — only if we later add a light attention reason; **not** in v1 of this feature.

### Conflict with budgets

Utilization is about **card limit**, not category budgets. A card can be under category budget and over the utilization target (or the reverse). Keep the two labels distinct in UI.

## UX copy (draft)

- Eyebrow / help: “A common tip is to keep used credit under about 30% of the limit. Yours can be different.”
- Warning pill: “Above your {n}% target”
- Edit sheet title: “Utilization target”
- Off state: “No target · we won’t flag utilization on this card”

## Data model (sketch)

Store on the card / account entity (Room + sync payload):

| Field | Type | Notes |
| --- | --- | --- |
| `utilizationTargetPercent` | `Int` | `0` = off; `1..100` = target. Room defaults every account to `30`; it applies only to a credit card with a limit. |
| (existing) limit, used / outstanding | unchanged | compute `used * 100 / limit` |

Migration: `INTEGER NOT NULL DEFAULT 30` backfills all existing accounts and gives new accounts the same default. A card without a limit does not show a target until a limit is set.

**As shipped (U6, Room v21):** `utilizationTargetPercent INTEGER NOT NULL DEFAULT 30`, with **0 = off** instead of null. Every row gets 30 from the column default, so a card that gains a limit later already has the default (with null-as-off there would be no way to tell "never set" from "turned off"). The cue only shows for a credit card with a limit > 0 and a target of 1–100; the threshold is exact (used × 100 ≥ limit × target), not the rounded percent. Phone: Accounts tile caption "Above your N% target", card detail summary plus a "Utilization target · N%" row that opens an edit dialog (empty or 0 = off). Sync: `utilizationTargetPercent` on the accounts payload; the web Cards tile shows "Above your N% target" (read-only; older phones omit the field, so it's treated as 30). Editing from the web is not in v1.

## Design (Figma)

- File: [ftracker — Redesign 2026](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD)
- Boards to extend: **M5 Accounts & cards** (tile + detail + edit target sheet), light and dark.
- Reuse: Status pill (warning), List row, Sheet header, Input / stepper for percent.
- Do not invent a new colour; use existing warning / marigold accents.

## Acceptance criteria

- [x] New credit card with a limit defaults to 30% target.
- [x] User can change target per card; value persists across restart and Sync Mode session.
- [x] Tile / detail show “above target” only when used/limit ≥ target and limit > 0.
- [x] No target when limit missing or target cleared.
- [x] Copy never claims a guaranteed credit-score outcome.
- [x] Unit tests for threshold math; no network calls.

## Out of scope (later)

- Bureau-linked scores, “improve my score” coaching, SMS to bank for limit increase.
- Global default in Settings that overrides every card at once (nice-to-have).
- Push notifications for crossing the target.

## Implementation

Room v21 persists the target on each account; `AccountMetrics` computes the exact threshold for the phone, and `cardMetrics.ts` mirrors it for the web. Android edits the per-card target; web displays it read-only. The Room schema and v20→v21 migration test cover the default backfill.

## Open questions

1. Should “used” mean statement outstanding, current ledger balance, or both (show which)?
2. For family / shared cards, is one target enough?
3. Default 30% for HDFC/SBI/etc. imports — confirm with Harsh before shipping.
