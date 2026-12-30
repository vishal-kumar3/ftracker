# Feature: spending insights (what changed, and why)

Status: deferred · build sequence finished (slices 1–8); remaining items under "Missing or wrong" are the ordered P2 slices in [`pending.md`](../planning/pending.md). Statement day from alerts and merchant normalization wait on [`parser-accuracy-plan.md`](parser-accuracy-plan.md). · slices 1–5 and 6a shipped (calendar, custom, rolling, and card-cycle periods; all four comparisons; Combined or one-account scope; money-kind tags and the bridge; the insight strip on Home and web Overview; the per-card rewards block with a manual points ledger); 6b-1 and 6b-2 shipped (HDFC and slice card statements parse in the browser; their rewards and charges are saved on the phone with the import, points as one Earned entry, and card detail shows the last statement's cost beside its rewards); slice 7 shipped (the insight strip adds budget pace and card due); slice 8 shipped (insight corrections: change category and "Not recurring"); P2-I1 shipped (Home and web Overview can scope insights to two or more approved accounts); S12 shipped (Month has What changed / Budgets / Adds up tabs, and budget setup shows three-full-month category averages when history exists)
Audience: product + implementers  
Related screens: Home (M1), Budgets (M6), Accounts & card detail (M5), web Overview  
Prerequisite: [`parser-accuracy-plan.md`](parser-accuracy-plan.md) (dedupe, account matching, statements/cycles)

All examples in this doc are **synthetic fixtures** (fake merchants, amounts, dates, and card masks such as `HDFC ••••1234`). Per [`privacy-fixtures`](../../.cursor/rules/privacy-fixtures.mdc), never replace them with real statement data.

## Why

Today ftracker answers one question: "how much have I spent this month, against my total budget?" Home shows a month total, a budget bar with a pace marker, and the month's list. The web Overview adds a % change only after you pick a custom range.

Real spending does not read well as one total:

- **Own money moves look like spend.** Transfers between your own accounts, savings pots, and card bill payments leave a bank account but are not new spending.
- **Cards run on cycles, not calendar months.** A card that runs 5th → 4th with a bill due on the 22nd never lines up with "November".
- **One-offs swamp trends.** A deposit, a trip, or an annual fee makes a month look "high" even when everyday spending fell.
- **Money comes back.** Refunds, cashback, friends paying back their share, and card rewards all change what a purchase really cost.
- **"+38%" explains nothing.** People want the cause in rupees: which category, which merchant, which day.

This feature makes Home tell a short, honest story about what changed and why. Totals and budget bars stay, but as support.

## What it is

- 3–5 plain-language **insight cards** at the top of Home (or a Spending tab), each tappable to the transactions behind it.
- A **bridge** from "money that left your accounts" to "real spend".
- **Comparisons** for a period the user chooses, against another period the user chooses, with causes in rupees.
- A **combined** view across all accounts, cards, and cash, a **per-account / per-card** view, and a **selected set** of two or more approved accounts.
- **Gross vs net** spend: what you paid at checkout vs what it cost after refunds, cashback, and (optionally) rewards.
- **Reward points** tracked per card: earned, redeemed, balance, and an estimated rupee value, clearly labelled as an estimate.

## What it is not

- Not a credit score, advice engine, or rewards catalog. We do not tell the user which card to apply for or how to redeem points.
- Not a cloud service. Everything is computed on the phone (the source of truth) and mirrored to the web over Sync Mode.
- Not a judgement. No "overspent", red verdicts, or shame language. Labels describe what happened: "Spent ₹2,140 more than the last cycle".
- Not a rewrite of the parser. Insights consume the ledger; fixing the ledger is the parser-accuracy plan.

## Period model

### Period kinds

| Kind | Example label | Notes |
| --- | --- | --- |
| Calendar month | "March" | Default for the combined view. IST (`Asia/Kolkata`) boundaries. |
| Card billing cycle | "HDFC ••••1234 cycle 5 Mar–4 Apr" | Per card only. Needs a known statement day (see prerequisites). |
| Custom range | "1 Mar–15 Mar" | Any start/end date the user picks. |
| Rolling window | "Last 30 days" | Convenience preset over custom. |

Open question: a "since payday" period (from the last credit the user marks as salary). Keep it out of v1, but the period model must allow adding it without a schema change.

### User-chosen comparison

The user picks **both** the current period and what to compare against. Comparison options:

1. **Previous equivalent period** (default): previous month, previous cycle, or the equal-length range just before a custom range.
2. **Same period last year.**
3. **Average of the last 3 equivalent periods** (smooths one-offs).
4. **Any other range** the user picks.

Rules:

- **Same-day-to-date by default while a period is still open.** On day 12 of a cycle, compare against days 1–12 of the comparison period, not its full total. A toggle shows "full period" instead.
  - **Shorter comparison period:** if the current day number exceeds the comparison period's length (day 30 vs February, or day 30 of a 31-day cycle vs a 28-day cycle), clamp to the comparison period's last day. The comparison then covers its full period.
  - **Always show day counts and per-day figures** when a clamp applies (e.g. "30 days vs 28 days, ₹520/day vs ₹540/day"), so the shorter side is never read as a like-for-like total.
  - **Closed periods** compare full period against full period; the day-count and per-day rule above still applies when lengths differ.
- If the two ranges differ in length (e.g. February vs March, or two custom ranges), show the day counts and a per-day figure next to the rupee totals.
- Every insight and chart names its period, e.g. "calendar month" or "HDFC ••••1234 cycle 5 Mar–4 Apr".
- The chosen period and comparison persist across restarts (a small preference, not a Room migration).
- **Web Overview keeps its own per-tab choice** (not mirrored from the phone through Sync; no Sync JSON change). Phone and web use the same period and comparison rules, so for the same choice they compute identical numbers (enforced by `spendParity` tests).

### Combined vs per-account

| Scope | Default period | Card cycles? |
| --- | --- | --- |
| **Combined** (all accounts + cash, same rows as Home and web Overview) | Calendar month | No: cycles differ per card, so combined uses calendar, rolling, or custom. |
| **One account / card** | Calendar month for bank/UPI; cycle for credit cards with a known statement day | Yes |
| **Selected set** (e.g. two cards) | Calendar month | No |

Combined counts each purchase **once**, on the day it happened:

- A card purchase counts on the card on the purchase date.
- The card bill payment from a bank account is **not** spend (already `repayment` / `bill_payment` tagged).
- Transfers between the user's own accounts are not spend (needs the own-transfer classification from the prerequisites).

Per-card view adds cycle facts: spend so far this cycle, days left, last bill, due date, paid status, and utilization for the cycle (see [`feature-credit-utilization-awareness.md`](feature-credit-utilization-awareness.md)).

**Selected set** (shipped): two or more live approved accounts. Combined still includes cash and unapproved-account rows. Selected keeps only rows whose `accountId` is in the set; cash is out. Default period is the calendar month. Combined and Selected never offer mixed card cycles; a stored `this_cycle` on Selected resolves as this month. The hero is spend only: no Combined budget and no one-card available credit. The Card cycles strip and the budget-pace insight stay Combined-only. Card due lists bills for cards in the set. Phone and web persist the choice locally; web does not sync it from the phone.

## Month presentation

The Home deck remains the entry point; period analysis lives on the Month screen, split into three tabs:

1. **What changed.** The selected period and scope, reviewed-spend total, comparison headline and causes, insights with their correction actions, budget pace, and card cycles. Comparison causes stay expandable; card rows still open card detail or statement-day setup.
2. **Budgets.** Combined-account category caps and progress, with an all-accounts note for a narrower spend scope. Budget setup shows "Usually ₹X" for categories with countable spend in the previous three complete IST months; the current partial month and categories without history do not produce recommendations.
3. **Adds up.** The text-first `SpendBridge`, including its correction actions for transfers, investments, one-offs, and split paybacks.

The period/scope chooser and comparison sheet retain the existing calendar, card-cycle, custom, and rolling choices, plus previous period, same period last year, three-period average, and custom comparison. The Month screen does not add prior-month ledger browsing; older transaction history and statement PDF import still require the dashboard.

### The bridge (synthetic example, combined, calendar month)

| Step | Amount |
| --- | --- |
| Money out of all accounts and cards | ₹62,400 |
| − Moved to your own accounts / savings | −₹20,000 |
| − Card bill payments (purchases already counted on the cards) | −₹9,800 |
| − Investments (if the user hides them from spend) | −₹5,000 |
| **= Gross spend** | **₹27,600** |
| − Refunds | −₹1,200 |
| − Cashback credited | −₹450 |
| − Friends paid back their share (once linked) | −₹2,300 |
| **= Net spend** | **₹23,650** |
| of which one-offs (marked by user or flagged) | ₹8,000 |
| **= Everyday spend** | **₹15,650** |

Each line is tappable. A text table is always shown alongside any waterfall chart (AGENTS.md: charts need a text takeaway plus a table/list alternative; colour is never the only signal).

### How a comparison should read (synthetic)

| `AXIS ••••5678` | Cycle ending 4 Mar | Cycle ending 4 Apr | Change |
| --- | --- | --- | --- |
| Groceries | ₹2,900 | ₹6,150 | +₹3,250 |
| Eating out | ₹1,400 | ₹1,820 | +₹420 |
| Local transport | ₹0 | ₹360 | +₹360 |
| Shopping | ₹3,100 | ₹2,240 | −₹860 |
| **Total** | **₹7,400** | **₹10,570** | **+₹3,170** |

Reads as: "₹3,170 more than last cycle. Most of it is one QuickMart trip on 18 Mar (₹3,600). Without it, you spent ₹430 less. New this cycle: 12 Metro Bus rides, ₹360."

Not: "+43%".

### Example insight cards (synthetic)

| Type | Title | Detail | Period chip |
| --- | --- | --- | --- |
| Change | ₹3,170 more on AXIS ••••5678 than last cycle | Mostly QuickMart on 18 Mar, ₹3,600. Without it, ₹430 less. | Cycle 5 Mar–4 Apr |
| One-off | One big payment kept out of your trend | ₹8,000 to Sample Stays on 2 Mar. Tap if this repeats. | March |
| Money back | Friends sent back ₹2,300 | 9 payments, counted against your share, not as income. | March |
| Rewards | ₹520 back this month across cards | ₹450 cashback credited + about ₹70 in points (estimate). | March |
| Card | HDFC ••••1234 bill ₹4,210, due 22 Apr | Paid ₹4,210 on 15 Apr. | Cycle 18 Feb–17 Mar |

Every insight has a correction action: "Not a one-off", "This is a transfer", "Split with friends", "Wrong category". Corrections are stored on the transaction (tags/category) so the next computation respects them.

### Recurring vs one-off

- **Recurring:** same merchant (normalized) at a regular cadence: monthly, quarterly, yearly. Show the real cadence ("about every 3 months"), not forced monthly.
- **One-off:** a single debit that is large relative to the user's own history (e.g. above 3× the median transaction in the scope and above a floor), or a user-marked `one_off` tag.
- **New habit:** a merchant or category that appears in the current period with repeated rows and was absent in the comparison.
- One-offs stay in gross and net spend. They are only separated in "everyday spend" and in trend lines.

## Budgets relationship

- Budgets stay as they are today: per-category caps in `category_budgets`, per calendar month. The Home total is the sum of caps.
- The Month Budgets tab shows category progress for the selected period when scope is Combined; for one account or a selected set, it explains that caps apply across all accounts rather than implying scoped caps. The budget editor's "Usually" amount is the mean spend for that category over the prior three complete IST months that contain spend, using the existing spend filter; no history means no recommendation.
- Budgets are **support** for insights, not the headline. Insight "budget pace" cards only appear when a category is running ahead of pace.
- For a card cycle or custom period, budget pace uses a **prorated** cap and says so ("prorated for 15 days").
- Budget bars use **net spend** (refunds and credited cashback already reduce spend, matching `PeriodSpend` today). The strip's per-category budget-pace insight uses **gross** spend in that category, like the category causes, because refunds and cashback carry their own categories. Points estimates never reduce budget usage.
- Figma M6 (per-category bars, "Where it went", 3-month average when setting a cap) is the visual target.

## Rewards, cashback, discounts, and points

### Gross vs net

| Term | Meaning | Counts toward budgets? |
| --- | --- | --- |
| **Gross spend** | What left the account/card for purchases (the charged amount). | — |
| **Refunds** | Money returned for a purchase (`refund` tag). | Reduces spend (today). |
| **Cashback credited** | Cash credited to an account or card (`cashback` tag). | Reduces spend (today). |
| **Instant discounts** | Discount at checkout. The alert only shows the charged amount, so the discount is invisible unless entered or parsed from a statement/offer line. | Never: the charged amount is already the spend. Shown only as "saved". |
| **Points earned** | Issuer reward points for a purchase or cycle. Not cash until redeemed. | Never. |
| **Points redeemed as statement credit / cashback** | Becomes a credit. | Reduces spend when credited (as cashback). |

Default comparisons use **net spend**. A toggle shows gross. Points are shown **beside** spend as "rewards value (estimate)", never silently subtracted, so a card's net spend is never inflated by unredeemed points.

### Rewards per card and combined

Per card, for the chosen period:

- Cashback credited (₹), points earned, points redeemed, points balance (as of the last statement), and expiring points if the issuer reports them.
- **Estimated rupee value of points** = points × user-set value per point (e.g. ₹0.25). Issuers differ (points, miles, coins, cashback-only), so the value per point is a per-card user setting, defaulting to unset ("value unknown").
- **Effective return rate** = (cashback credited + estimated points value) ÷ eligible spend on that card.

Combined:

- Total cashback credited, total estimated points value (only for cards with a value set), and a combined return rate.
- Points are never added across cards as a raw number (1 point on one card ≠ 1 point on another). Combined shows rupee values only.

### Data sources for rewards (in order of trust)

1. **Card statement summary** (opening balance, earned, redeemed, expired, closing balance). Best source; needs browser statement parsers to extract the rewards block.
2. **Notification alerts** mentioning points earned/redeemed or cashback credited.
3. **Estimate** from the card's reward rate (`rewardBaseBps`, `rewardCategoryJson`) × eligible spend. Always labelled "estimate".
4. **Manual entry** of a balance or a redemption on card detail.

### Product questions (open)

- Issuer reward types differ: points vs cashback-only vs co-branded coins. Do we model "reward currency" per card (name + value per unit) or keep v1 to points + cashback?
- Should cashback that arrives in a later cycle be attributed to the original purchase's period or to the credit date? Proposal: credit date by default (matches statements), with an optional link to the purchase.
- Should instant discounts be captured at all in v1? Proposal: no automatic capture; allow a manual "saved ₹X" field later.
- Should fees, interest, GST on fees, and fuel surcharge show as their own line ("cost of the card") against rewards? Proposal: yes, in the per-card rewards block, once statements parse them.

## What the app has today vs what is missing

Historical implementation snapshot before S12, from reading `origin/main` after slices 1–4 plus the slice 5 change (unit tests only; no device run). See "Month presentation" above for the later phone UI.

**Already there**

- Slice 1 engine (phone, pure Kotlin): `SpendPeriod` (calendar month, custom range, rolling window), `SpendBreakdown` (gross / refund / cashback / net, per category and merchant), `SpendComparison.compare` (same-day-to-date, clamp, `showPerDay`, top 3 causes; category causes gross, merchant causes net), `SpendScope.Combined`.
- Slice 2, Home: a comparison card under Needs you ("₹X more than {label}"). Causes stay collapsed until **Tap to see what moved**; then top 3 category and merchant causes, day counts and per-day figures when `showPerDay`, and "Counts reviewed spends only". The change insight stays off while this card is visible. A bottom sheet picks the period (This month, Last month, Last 30 days, Custom range) and the comparison (Previous period, Same period last year, Average of last 3, Custom range), plus Same days so far / Full period while the period is open. The choice persists in `ftracker_prefs` (`SpendChoicePreferences`). The hero total (over the whole period, so it matches the ledger even with future-dated rows; the comparison card stops at today), label, and the ledger list follow the chosen period; "Last 30 days" is a closed window (no pace-to-go, "₹X under budget" chip), as are past months; when only the first N days of a comparison period were counted the headline says "the same days of {month}"; per-day figures are whole rupees; count-based labels ("Last N days", "the average of the last N months") live in plurals resources via `SpendLabelText`; the budget cap is prorated by period length (30-day month) for anything but a calendar month and says so.
- Slice 2, web Overview: the same card and pickers (`ComparisonCard.svelte`), using `analytics/spendComparison.ts` (a mirror of the phone engine) and its own `localStorage` choice (`ftracker.overview.spendChoice`, not synced from the phone). It reads all active rows (Combined scope), not the Overview filter bar. The existing % change and `sumSpendByCategory` stay net and secondary.
- Slice 3, card cycles: `accounts.statementDay` (Room v16, nullable 1–31) is the cycle **closing** day, set on a credit card in the card-detail edit sheet. `AccountStatementDay.resolve` (web `statementDayOf`): the user-set day wins, else the IST day of the latest live statement's `statementDateEpochMs`, else unknown (no cycle period, no cycle facts; never guessed from the due date). `SpendPeriod.CardCycle` (web `kind: "cycle"`) closing in month M is `[close(M−1)+1, close(M)+1)` with `close = min(day, month length)`, so day 4 gives "5 Mar–4 Apr", day 31 equals the calendar month, and cycles never gap or overlap; previous / last year / average of 3 step by close month, and `compare()` clamps 31 vs 28 days unchanged. The period sheet (Home) and Overview card add an account picker (persisted locally, not synced). Combined and one-account stay as they were; P2-I1 adds a selected set of two or more approved accounts. A credit card with a known day offers This cycle / Last cycle and defaults to This cycle, other accounts This month; Combined and Selected never offer a cycle. Stored choices fall back safely (gone account → All accounts + This month; no day → This month). The hero total, ledger list, and comparison follow the scope; a current cycle is open and a past one closed. All accounts compares against the category budget (prorated for a non-calendar period, and it says so). One-account scope never uses that combined budget: a credit card shows that card's available credit (`AccountMetrics.forAccount`), and any other account shows no comparison (so no pace or safe-to-spend). A stored scope pointing at an archived or unapproved account falls back like a gone one. Sync `PUT` treats only an absent `statementDay` as unchanged; `0` or any value outside 1–31 (other than null) is a 400. Combined Home and Overview show a **Card cycles** strip: "{card} cycle 5 Mar–4 Apr", spend so far and days left, and last bill / due / status only when a `card_statements` row exists; a card with no day gets a "Set statement day" row (opens card detail). Sync account GET/POST/PUT carry an optional `statementDay` (PUT without it keeps the phone's value). `AccountRepository.updateAccount` no longer takes `rewardCategoryJson` / `colorHex` and keeps the stored values, so phone edits stop wiping them. Rewards estimates stay on the calendar month.
- Phone and web agree on the shared `spendComparison.fixture.json` (Kotlin `SpendComparisonParityTest`, web `spendComparison.test.ts`), including a March 31 vs February clamp, a 23:30 / 00:30 IST month edge, an empty comparison, net floored at 0, a repayment-tagged debit, average-of-3 with a clamp, same period last year from 29 Feb, a future custom range, an exact zero delta, card cycles (user-set vs learned day, 31 vs 28-day clamp, closed last cycle, average of 3 cycles, last year, learned day 31 in February, unknown day falling back to this month, other cards excluded, Combined ignoring a cycle, a cycle across year end), and selected sets (two cards, calendar month, cash and other cards excluded; selected never uses a cycle) (28 scenarios), under the default zone, `TZ=UTC`, and `TZ=America/Los_Angeles`.
- `PeriodSpend.forCurrentMonth` (phone) and `spendContributionMinor` / `monthBounds` / `previousMonthBounds` (web `aggregates.ts`, IST like the phone): calendar-month spend = reviewed DEBIT (except `repayment` / `bill_payment`) − CREDIT tagged `refund` / `cashback`; unreviewed and possible-duplicate rows excluded.
- Home hero with budget pace (`HomeUiModels.pace`) and safe-to-spend; web Overview % change only for a custom range vs the previous equal range (`previousEqualRange`).
- `MoneyInSignals` classifies refund / cashback / repayment / bill payment at capture, tags and auto-approves them; `generic-cashback` pattern in `IndianBankTransactionPatterns`; built-in `cashback` and `refund` categories.
- Rewards estimate (`AccountMetrics.estimateRewardsMtd`, web `estimateRewardsMinor`) now uses the shared spend filter (`SpendFilter` on the phone; `spendContributionMinor` on web) and IST month bounds. It still uses the calendar month, not the card cycle.
- `AccountEntity.rewardBaseBps` and `rewardCategoryJson`; card detail shows `estimateRewardsMtd` (phone `AccountMetrics`, web `cardMetrics.estimateRewardsMinor`). The add/edit account dialog sets the base %; category overrides are not settable from the UI yet, and phone edits keep whatever is stored.
- `card_statements` with total/min due, due date, `statementDateEpochMs`, paid and status.

- Slice 4, money-kind tags and the bridge. Well-known tags, one set of constants on phone (`MoneyKindTags`) and web (`aggregates.ts`): `own_transfer` (not spend), `investment` (kept in spend by default; the user can hide it, persisted in `SpendChoice.hideInvestments` / the Overview choice, never synced), `split_payback` (a credit that nets like a refund once tagged; untagged credits stay ignored), `one_off` (stays in gross and net, only leaves everyday spend). `SpendFilter.kindOf` (web `spendKindOf`) is the single filter: precedence own transfer, then `repayment` / `bill_payment`, then investment; `SpendBreakdown`, `PeriodSpend`, the comparison card, the rewards estimate and the web hero all use it, so a transfer or bill payment is never a category or merchant cause. `SpendBridge` (web `spendBridge.ts`) gives money out, minus own transfers, minus bill payments, minus hidden investments = gross, minus refunds, cashback, split paybacks = net (floored at 0), of which one-offs, = everyday, for the whole period (the comparison card still stops at today). Phone: the hero's "See how this adds up" (or the amount) opens a table; each line lists its transactions, and a row's correction dialog ticks or unticks the kinds that fit it (debits: own transfer, investment, one-off; credits: split payback), saved as tags through the same last-write-wins path as a Sync annotation edit. Web: `BridgeCard` on Overview with the same lines, a Correct action per row, and the hide-investments checkbox. Auto one-off: a plain spend debit (not tagged `investment`, `own_transfer`, `repayment` or `bill_payment`) is flagged when it is at least ₹5,000, above 3× the median spend debit of the scope across the whole ledger, and the scope has at least 5 such debits (upper-middle median); a `not_one_off` tag ("Not a one-off") overrides the flag and is cleared when the user ticks one-off again. Free-text tags in the edit dialog still work for all of these. Phone and web agree on a `bridge` section of `spendComparison.fixture.json` (4 scenarios, plus 2 `autoFlag` scenarios with their own rows: an auto-flagged debit, the exactly-3× edge that is not flagged, the ₹5,000 floor that is flagged, a `not_one_off` row and a large investment that is not auto-flagged). U1 corrections: on the phone the auto-flag hint is part of the one-off checkbox label (a dialog message hid the checkbox list); phone and web only change the one-off state when the user changed the one-off box, so changing another kind on an auto-flagged row does not pin `one_off` (`MoneyKindTags.applyCorrection` / `applyMoneyKindCorrection`); the money kinds and `not_one_off` are written before other tags so the 8-tag cap cannot drop them; the web Overview previous-period figure passes `hideInvestments` like the current one.
- Slice 5, insight strip. `InsightStrip.pick` (web `insightStrip.ts`, `pickInsights`) turns the comparison result, the bridge, and the scope's spend rows into at most 5 insights, in priority order: **change** (the delta, its top same-direction merchant cause, and "without it"), **one-off** (the bridge's one-off rows: count, total, largest), up to 2 **new habits** (a merchant with 3+ spends in the period and nothing in the comparison, biggest first; tightened in U2), and one **upcoming recurring** merchant. Recurring = spends on 3+ distinct IST days where every gap fits one cadence (weekly 5–9 days, monthly 25–35, about every 3 months 80–102, yearly 345–385) and the next expected day (last + cadence) falls today through the next 7 days; only while the period is still open. A kind with nothing to say is skipped, so the strip can be empty (the card hides). Every insight carries its transaction ids. Phone: a "What changed" card under the comparison card; the change insight stays off while that comparison card is visible. Tapping an insight lists its transactions and tapping a row opens the money-kind correction (own transfer, investment, one-off, split payback), the same path as the bridge. Web: `InsightStrip.svelte` above the bridge; each insight expands to its rows with one correction button ("Not a one-off" for one-offs, otherwise "This is a transfer"). Phone and web agree on an `insights` section of `spendComparison.fixture.json` (2 scenarios: an open month with all four kinds, and a closed month with none). Budget pace and card due joined the strip in slice 7.
- Slice 6a, rewards block. Room v17: `accounts.pointValueMilliRupees` (value of one point, ₹0.25 = 250, null = "value unknown") and a `reward_entries` points ledger (`EARNED`, `REDEEMED`, `EXPIRED`, `BALANCE` snapshot; soft-delete). `RewardsSummary` (web `cardRewards` / `combineRewards` in `cardMetrics.ts`): eligible spend = the shared spend filter's gross for that card, cashback = cashback-tagged credits by **credit date**, earned value = points earned × value per point (floored to a paisa), return rate = (cashback + earned value) ÷ eligible spend; the balance is the latest snapshot plus later movements. A card without a value keeps its points out of the rate and says so. Combined (Accounts screen on the phone, Cards view on web) is the IST calendar month across live approved credit cards, in rupees only; cards with points but no value are counted and named as left out. Card detail (approved credit cards) shows "Rewards · this cycle 5 Nov–4 Dec" when the statement day is known, else "this month", the rate as "(estimate)", earned / redeemed / expired, the balance and its ≈ value, the latest 20 entries with Delete (Undo on the phone, a confirm step on web), and Set point value / Add points dialogs (today's entry keeps the current time, past dates use the IST day start, no future dates). Points are shown beside spend and never subtracted from it. Sync: account GET carries `pointValueMilliRupees`; `/api/v1/rewards` lists, adds, and deletes entries and `PUT /rewards/value/{accountId}` sets the value (`mobile/docs/local_sync.md`). Phone and web agree on `rewards.fixture.json` (`RewardsParityTest`, `rewards.test.ts`). v1 answers to the open questions: points plus cashback only (no reward-currency model), cashback by credit date, no instant-discount capture, points never summed across cards.
- Slice 6b-1, statement rewards and charges (browser only). `ParsedBankStatement.rewards` (`StatementRewardsSummary`, null for bank accounts) carries cashback credited, points earned (and the issuer's name for them), interest, fees and surcharges, and GST, each null when that statement format does not print it. The HDFC card parser now reads the real layout (`DD/MM/YYYY| HH:MM … C 1,000.00`, credits `+ C`); cashback is the cashback rows minus reversals (the "Cash Back Summary" table is ignored because it repeated across cycles), interest is the FINANCE CHARGES figure, GST is the `IGST`/`CGST`/`SGST` rows, and the row totals are checked against the printed payments and purchases. A new slice parser (`slice_credit_card_parser.ts`, bank code `SLICE`, accepted by the phone's statement import) reads the two-line rows of Spends, Refunds & repayments, and Cashback, checks each against the summary, and reads Cashback, Interest, Surcharge, the GST details, and "monies Earned". Both were checked locally against real statement text (not committed); fixtures in `statement_examples/` are synthetic in the same layout. The Import preview shows a "Rewards and charges on this statement" block.
- Slice 6b-2, statement rewards stored. Room v18 `statement_summaries`: one row per card and period end (cashback, points earned and their name, interest, fees, GST; null = not printed), so a re-import updates it in place. `POST /imports/statements` takes an optional `rewards` object (credit card only, both period bounds required) and saves it in the same Room transaction as the rows (`StatementSummaries.upsert`). The first save with points > 0 adds one `EARNED` entry dated at the period end (clamped to now), note "From statement", linked by `rewardEntryId`; a re-import never adds points again and never brings back an entry the user deleted. `GET /api/v1/rewards/statements` lists the summaries. Card detail (phone) and the web rewards block show **Last statement · {period}**: the cost of the card (interest + fees + GST that it prints) beside what it gave back (statement cashback + points × value per point), with "Not shown" for anything Ftracker did not find (it says the cost may be higher, since some fee lines are not read yet) and "value per point not set" for unvalued points. The dashboard sends the rewards only into a credit card with both period dates read (`rewardsToSave`), and the Import preview says whether they will be saved. The statement cashback stays out of the return rate, which already counts cashback rows. Phone and web agree on a `statementCosts` section of `rewards.fixture.json` (5 scenarios).
- Slice 7, budget pace and card due in the strip. Order is now change → one-off → **budget pace** → **card due** → new habits → recurring (still at most 5). Budget pace (`InsightKind.BUDGET_PACE`, web `budget_pace`) shows in Combined scope only, while the period is open, and never for a rolling window (same as the hero). Per budgeted category it takes gross spend to date (the shared spend filter, rows in that category) against the monthly cap, prorated by days ÷ 30 for anything but a calendar month (as `PeriodSpend`); pace = cap × elapsed days ÷ period days. A category counts when it is over its cap, or ahead of pace by at least 10% of the cap (`BUDGET_AHEAD_MIN_PERCENT`), so a small day-one spend is not flagged. The strip shows an over-cap category first, then the one furthest ahead ("Groceries is ahead of pace" or "Groceries: ₹685 over budget", "₹X of ₹Y so far. Pace for today is ₹Z.", "Budget prorated for N days." when prorated, and how many more categories are ahead); it lists that category's rows. Card due (`CARD_DUE`, web `card_due`) shows while the period is open: the first overdue, else due-soon (7 days, `DueTimeline.classify` / `classifyDueGroup`), live statement with money still owed, for a live, approved, unarchived credit card in scope (the Card cycles set; Combined = all cards, one account = that account only). It reads "{card} bill ₹X · due {date}" or "· overdue, was due {date}", says Ftracker does not pay banks, counts other bills needing attention, and opens card detail instead of a row list. Phone and web agree on the shared `insights` fixture (10 scenarios, including the 5-item cap, over cap, an over-cap category outranking a bigger one, a prorated custom range, a rolling window, a one-account scope, deleted, archived, and unapproved cards, and a closed period). The web strip reads budgets from the browser copy that the Budgets view refreshes from the phone, so it can lag the phone until Budgets is opened.
- Slice 8, insight corrections. Every row an insight lists can change category (phone: Change category in the row's correction dialog, a single-choice list of the catalog; web: a category picker on the row), through the same last-write-wins path as any category edit, with Undo (phone toast via `HomeEffect.ShowUndo`, web store toast). A recurring insight offers **Not recurring**: it adds the tag `not_recurring` (`MoneyKindTags.NOT_RECURRING`, web `NOT_RECURRING`) to the newest of its rows that still has room for a tag (`notRecurringTarget`, so no user tag is pushed out; the action hides when every row is full), with Undo. Recurring detection skips any merchant with an in-scope spend carrying that tag, so the dismissal survives new payments; it is not a spend kind and changes no total. It is undone by removing the tag in the edit sheet, or by deleting that row. Phone and web agree on an 11th `insights` fixture scenario (the open month with one Sample Stream row tagged: no recurring insight).
- U2, strip rules. **Recurring** looks only at the merchant's latest IST days: from the last day (or the one before it, when the last is an extra purchase sooner than the cadence) it walks back while gaps fit one cadence, allowing one irregularity in the run, either a doubled gap (one missed period) or one extra purchase between regular ones; it needs 3+ days in the run (`recurringRun`, web `recurringRun`). The next day is the run's last day + 7 days for weekly and + 1, 3 or 12 calendar months otherwise (clamped like `plusMonths`, so 31 Jan → 29 Feb), and the insight shows from 3 days late (`RECURRING_LATE_DAYS`) to 7 days ahead. **New habit** needs gross spend on 3+ distinct IST days in the window and none at all in the full comparison period(s) (every period of an average basis, not only the same days to date). Phone insight dates format in IST on any device zone. The shared fixture has 16 `insights` scenarios (including selected-set card due) and both sides now compare each insight's date (`dateMs`).
- One-account scope hero says "available on this card" (`home_period_spend_vs_available_card`); Combined keeps "available across cards".
- P2-I1, selected-set scope. `SpendScope.Selected` (web `{ kind: "selected", accountIds }`) keeps rows on two or more live approved accounts. Combined still includes cash and unapproved-account rows; Selected drops cash and any row outside the set. Phone Home period sheet: **Accounts** chips are multi-select; **All accounts** is exclusive; tapping the only selected account chip keeps that one-account scope. Persist `insights_scope_accounts` in `ftracker_prefs`; the old `insights_scope_account` still loads. Web Overview: All / one-account select plus **Several accounts** checkboxes, which mirror the current scope (one ticked for a one-account scope, none for all accounts). Choice stays in `localStorage` (`ftracker.overview.spendChoice`), not synced from the phone. Picking Selected defaults the period to this calendar month. Stored `this_cycle` on Selected resolves as this month. Gone, archived, or unapproved ids drop; one remaining id becomes one-account; none remaining falls back to Combined + This month. Selected hero is spend only (`PeriodSpendComparison.NONE`): no Combined budget and no one-card available. Card cycles strip and budget-pace insight stay Combined-only. Card due lists bills for cards in the set. Phone label: "2 accounts · December compared with November" (`home_compare_scope_selected`). No Room and no Sync JSON; Room stays v25.

**Missing or wrong**

- The statement day is learned when a statement alert carries a statement date, or from the post day when the text says the bill “is generated”; otherwise it stays `null` and the card needs the day set by hand.
- The strip has no 'Split with friends' action (a credit can already be ticked as a split payback). 'Not recurring' is per merchant key and only counts tagged rows in the current scope, so a dismissal made on one card may not apply in another card's scope. There is no list of dismissed merchants; removing the tag in the edit sheet brings one back. Recurring is by merchant name only (no merchant normalization yet, parser plan), so two spellings of one merchant count as two.
- The parser never sets the new kinds (own transfer, investment, split payback): they only exist when the user ticks them. No auto-linking of paybacks to purchases, and no "Split with friends" or "Wrong category" actions beyond the bridge's tag toggles.
- Statement rewards (after 6b-2): only the latest statement's cost shows; there is no history of statement costs or a cost line in the combined (all cards) figure, and a summary cannot be deleted (a re-import overwrites it). A re-import does not change the points entry it created earlier, even if the points figure changed. HDFC fee rows (annual or late fee) and slice fee lines other than Surcharge are not read yet: no redacted sample shows them. Other HDFC cards with reward points have no parser for their points block. Notification alerts about points are not parsed either. The older `rewardBaseBps` "Est. rewards MTD" estimate still shows separately and stays on the calendar month.
- No capture of instant discounts, fees, interest, or GST as distinct kinds.
- Cashback is not linked to the purchase that earned it.

## Data prerequisites

Insights are only as honest as the ledger. Before cause-level comparisons ship as trustworthy, the following from [`parser-accuracy-plan.md`](parser-accuracy-plan.md) must land:

1. **Dedupe** (duplicate notifications for one transaction), otherwise "more than last month" double-counts.
2. **Account matching** so card rows land on the right card (per-card and cycle views depend on it).
3. **Statement and repayment parsing** so `card_statements` exist and each card has a cycle.
4. **Money-kind classification**: own transfer, card bill, investment, split payback, refund/cashback, income.
5. **Merchant normalization** so causes and recurring detection group the same merchant.

Until then, any insight UI must carry an honest label such as "Counts reviewed spends only" and must not claim cycle facts for cards without statements.

## Build sequence (first slices)

| # | Slice | Depends on | Cursor model / mode |
| --- | --- | --- | --- |
| 1 | **Period + comparison engine (domain only).** `SpendPeriod` (calendar month, custom range, rolling window), scope (combined / one account), gross/refund/cashback/net breakdown, same-day-to-date comparison, per-category and per-merchant rupee deltas. Pure Kotlin + unit tests. **1b (same slice): rewards estimate parity fix.** Fix `estimateRewardsMinor` in both `mobile/app/src/main/java/com/ftracker/mobile/feature/accounts/domain/AccountMetrics.kt` and `web/src/lib/analytics/cardMetrics.ts`. Both reuse the `spendContributionMinor` exclusions (deleted, `isPossibleDuplicate`, `repayment` / `bill_payment` tags; reviewed-only on the phone). Adds a parity case to `web/src/lib/analytics/spendParity.test.ts` and a matching Kotlin unit test. No Room, Sync, or UI changes; the only non-domain edit is the web analytics change in 1b. Also covers the rolling window and the comparisons same period last year and average of the last 3 equivalent periods. | — | Sonnet 5.5 medium, Build |
| 2 | **Home comparison card (UI revamp). Shipped.** Period (calendar month, custom, rolling) + comparison picker (previous, same last year, 3-period average, custom), "₹X more/less than {period}" with top 3 causes, honest data label. Web Overview parity using the same rules (`spendParity` tests). | 1 | Sonnet 5.5 medium, Build |
| 3 | **Card cycle periods. Shipped.** Per-card statement day (Room v16 + optional Sync field, else learned from statements), cycle period in the engine, account scope picker, This / Last cycle, per-card cycle strip in Combined. | Parser plan statements | Opus 5.5 medium, Plan → Build |
| 4 | **Money-kind tags + bridge. Shipped.** `own_transfer`, `investment`, `split_payback`, `one_off` tags; bridge view on Home and web Overview; tag corrections from a bridge line. | Parser plan classification | Opus 5.5 medium, Plan → Build |
| 5 | **Insight strip. Shipped.** Rules that pick 3–5 insights; one-off, new-habit, and recurring detection. | 1–4 | Opus 5.5 medium, Plan → Build |
| 6 | **Rewards block.** 6a **shipped**: value per point per card, manual points ledger, effective return rate per card (this cycle or month) and combined (Room v17 + Sync). 6b-1 **shipped**: HDFC (real layout) and slice card parsers read cashback, points earned, interest, fees, and GST; Import preview only. 6b-2 **shipped**: stored on the phone (Room v18 `statement_summaries` + Sync), points as one Earned entry, and the last statement's cost beside its rewards on card detail and web. | 3 | Opus 5.5 medium, Plan → Build |
| 7 | **Strip: budget pace + card due. Shipped.** Budget-pace and card-due insights in the strip, in the documented priority order; no Room or Sync change. | 5, 3 | Opus 5.5 medium, Plan → Build |
| 8 | **Strip: corrections. Shipped.** Change category on any listed row and a "Not recurring" dismissal (a `not_recurring` tag), both with Undo; no Room or Sync change. | 5 | Opus 5.5 medium, Plan → Build |

## Acceptance criteria (feature as a whole)

- [ ] User can choose the current period (calendar month, card cycle, custom, rolling) and the comparison (previous, same last year, 3-period average, custom); choice persists. Delivered by slices 1 and 2 (calendar, custom, rolling, all four comparisons) and slice 3 (card cycle, shipped).
- [ ] When comparison periods differ in length, the shorter one is clamped and day counts and per-day figures are shown.
- [ ] Phone and web compute identical numbers for the same period and comparison; web keeps its own choice.
- [ ] Combined, per-account, and selected-set scopes all work; combined never double-counts a card purchase and its bill payment.
- [ ] Every comparison shows the change in rupees and the top causes; percentages are secondary.
- [ ] Net spend is the default; gross is one tap away; points are shown as an estimate beside spend and never reduce budgets.
- [ ] Every insight names its period, links to its transactions, and offers a correction.
- [ ] Every chart has a text takeaway and a table/list alternative.
- [ ] Money stays `Long` paise; IST boundaries; unit tests use synthetic fixtures only.

## Later / out of scope

- **Optional link to fcatalogue (FCollection).** ftracker and fcatalogue are related products, and a future optional link is intended: one transaction could map to several purchased items, linked to fcatalogue owned items and buying plans. This is explicitly **not** part of v1 or this feature. No API, schema, sync, or build work is planned now; any future link must stay optional and local-first.
- Item-level purchase tracking inside ftracker (deferred).
- "Since payday" period (open question above).
- Bureau scores, card recommendations, redemption advice, or any cloud aggregation.
