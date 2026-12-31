# Pending implementation plan

Status: 2026-12-21 · checked against `main` @ `5328b61` (PR #74) · items already shipped are left out    
Updated 2026-12-12: added P0b (parsing and identity mapping) against `main` @ `f3f6f9e`.  
Updated 2026-12-12: recorded the owner decisions for P0b (see spec "Decisions (2026-12-12)"), added P-P1, and numbered the implementation order.  
Updated 2026-12-12: recorded decision 5 (identifiers shown in full in the app; every export asks Masked or Full) and added P-X1.  
Updated 2026-12-12: Figma P2, P3 and P5 updated to match the decisions; new frame P7 (export Masked or Full) linked.  
Updated 2026-12-21: re-checked `main` after #59–#74. Ticked S5, S8, P-C5, and the P2 Title-Case leftover. Filled PR #59 on slices that still said “PR pending”. Next ordered slice is **P-U1**.  
Updated 2026-12-21: P-U1 shipped on `develop`. Next ordered slice is **P-C3**.  
Updated 2026-12-21: P-C3 shipped on `develop`. Next ordered slice is **P-C4**.  
Updated 2026-12-21: P-C4 shipped on `develop`. Next ordered slice is **P-R4**.  
Updated 2026-12-22: P-R4 shipped on `develop`. Remaining pending items are P2.  
Updated 2026-12-22: split the bundled P2 insights line into ordered slices. Sample-blocked items stay unchecked until redacted samples exist. Next ordered slice is **P2-I1**.  
Updated 2026-12-22: P2-I1 shipped on `develop`. Next ordered slice is **P2-I2**.
Audience: implementing agents and Harsh  
Sources: [`parser-accuracy-plan.md`](../features/parser-accuracy-plan.md), [`spending-insights.md`](../features/spending-insights.md) ("Missing or wrong"), [`feature-credit-utilization-awareness.md`](../features/feature-credit-utilization-awareness.md), open review findings on PRs #23 and #24, [`docs/canvases/`](../canvases/) audits. Each item below was re-checked in code on `main`.

**Privacy.** `parser-accuracy-plan.md` was rewritten with synthetic examples in S0 (#34). Never copy real text, merchants, amounts, names or card digits into docs or fixtures. Every fixture is synthetic (`HDFC ••••1234`, `SAMPLE SHOP`, ₹123.45) per [`privacy-fixtures`](../../.cursor/rules/privacy-fixtures.mdc).

## How to work this list

1. `git fetch && git switch -c fix/<slug> origin/main` (or `feat/<slug>`). One slice per branch and PR. Never commit to `main`.
2. Take the **first unchecked slice** in order. If it says "Opus · plan first", write the plan in the PR description (or ask) before building.
3. Implement with tests (synthetic fixtures), update the slice's human docs and, when a gap closes, `docs/canvases/` (see `AGENTS.md` Definition of done).
4. In the **same PR**, tick the slice's checkbox here and add the PR number. If you ship only part of it, split the leftover into a new unchecked line under it.
5. `gh pr create`, add the label `READY TO MERGE`, wait for green CI (mobile + web). Fix review findings on the same branch while the PR is open; after merge, start the next slice from fresh `origin/main`.

Model hints: **Sonnet · build** for patterns, copy and small UI fixes; **Opus · plan first, then build** for Room migrations, linking, sync, or cross-cutting rules.

---

## P0 · Parser correctness (notification → ledger)

Shipped already (do not redo): dedupe of Gmail re-posts and account-less twins (#32), sender-first bank, Axis catch-all fix, `*` and gateway prefixes in merchants, zero-width characters in amounts, Slice Gmail spend, Gmail bundle split, adb posts ignored in release (#33).

- [x] **S0 · Housekeeping (Sonnet · build)** — PR #34  
  Goal: no real data in the working tree; e2e scripts run on any day.  
  Do: rewrite the real examples in `docs/features/parser-accuracy-plan.md` as synthetic ones (keep findings and fix rules; history rewrite only if Harsh asks). Fix `mobile/docs/home_totals_e2e.sh`, which hard-codes the alert date `12-07-26`: use today's date (IST) and a synthetic card suffix.  
  Accept: `rg` finds no real-looking names, UPI IDs or card digits in `docs/`; script posts alerts dated today.

- [x] **S1 · Card statement alerts (Sonnet · build)** — PR #35  
  Goal: bill alerts create `card_statements` rows.  
  Files: `RegexTransactionParser.kt` (`parseStatement`, `dueDateToken`, due-date formatter list, `:65`, `:96`), `RoomTransactionInboxRepository.kt` (`:226` digitless drop), `RegexTransactionParserTest.kt`, `supported_transaction_patterns.md`, `transaction_parser.md`.  
  Do: add the bill-app "smart statement … bill amount … due date" shape and the UPI-app "credit card bill … is now generated, due in N days <yyyy-MM-dd>" shape; due dates `MMMM d, yyyy`, `MMM d, yyyy`, `yyyy-MM-dd`, ordinal `d'th' MMMM, yyyy`; store due date at **IST** start of day (today UTC); fill `statementDateEpochMs` when the text carries a statement/generated date (today always `null`); ignore "eligible for conversion to EMI" promos; a statement with no card digits resolves to the issuer's single active credit card instead of being dropped; skip a statement that already exists for the same account + due date + total.  
  Accept: synthetic fixtures for each shape parse with total, due date (IST), statement date where present; EMI promo → no statement; digitless → linked when exactly one card, dropped when 0 or 2+; reposted bill → one row.

- [x] **S2 · Repayment alerts (Sonnet · build)** — PR #36  
  Goal: card bill payments land as repayments on the right card.  
  Files: `IndianBankTransactionPatterns.kt`, `MoneyInSignals.kt`, `RoomTransactionInboxRepository.kt` (`persistParsedResult`), `AccountMatcher.kt`, parser + repository tests.  
  Do: card-issuer email "we've received your repayment of ₹N for the <issuer> credit card"; bank SMS "Online Payment of Rs.N vide Ref# R was credited to your card ending NNNN" (keep the reference); bank-app/wallet "Your payment of Rs.N to … CC BILLPAY … successful" as `BILL_PAYMENT` debit; bill-payment-app "credit card payment was successful … amount paid … UTR" as evidence of the same repayment (match amount + card + day; never a second credit); a repayment without digits goes to the issuer's single active credit card.  
  Accept: each synthetic shape → one repayment/bill-payment row with reference; confirmation + bank SMS for one payment → one repayment.

- [x] **S3 · Repayment ↔ statement linking (Opus · plan first)** — PR #37  
  Goal: paid/status on statements is right and idempotent.  
  Files: Room v18 → v19 migration + schema JSON, new `statement_payments(statementId, transactionId, amountMinor)`, `RoomTransactionInboxRepository.linkPaymentIfTransfer` (`:741`), mark-paid/undo, Sync GET for statements.  
  Do: allocate a repayment to the **latest** open statement whose statement date ≤ payment date (not the earliest open one); on statement insert, apply repayments captured since its statement date (or previous due date); carry excess as card credit; derive `paidMinor`/status from links so undo, replays and mark-paid agree.  
  Accept: tests for payment before statement, the same statement reposted many times, payment larger than an old small bill, undo; migration test; `ledger-invariants` kept.

- [x] **S4 · Account matching and own-account transfers (Opus · plan first)** — PR #38
  Goal: rows land on the right account; moving money between own accounts is not income or spend.  
  Files: `AccountMatcher.kt` (`:97-104`), `RoomTransactionInboxRepository.kt`, `PossibleDuplicateMatcher`, Accounts UI for merge.  
  Do: when an alert has no digits and exactly one active account matches bank + kind, use it; compare last digits by suffix (3 vs 4 digits); IMPS/NEFT/UPI reference seen on a debit from own account A and a credit to own account B → one `TRANSFER` with `transferCounterpartyAccountId`; offer to merge a card that was auto-created under the wrong issuer (same digits, card-issuer app vs partner bank) into the right one.  
  Accept: synthetic IMPS debit + credit with one ref → one transfer, not income; suffix match test; merge keeps transactions and statements, with undo or confirm.

- [x] **S5 · Missing bank formats (Sonnet · build)** — P-E2 #57, P-E3 #58, plus earlier SBI/HDFC/Navi patterns; remaining ICICI/cashback/Slice shapes in #69  
  Goal: common alerts that today give no candidate parse.  
  Files: `IndianBankTransactionPatterns.kt`, `RegexTransactionParserTest.kt`, `supported_transaction_patterns.md`.  
  Do (synthetic fixtures for each): ICICI SMS account credit (NEFT info + balance) and IMPS debit with counterparty account; ICICI iMobile IMPS email (parse `p.m.` times); SBI NEFT credit email (UTR, sender); HDFC card SMS with `yyyy-MM-dd:HH:mm:ss` time; Navi "received … deposited in your <bank> account"; Amazon Pay "was paid on Amazon.in" and "your payment of ₹ N to <merchant> was successful".  
  Accept: each fixture → amount, type, bank, digits, reference/time as listed.

- [x] **S6 · Date-only times and noise (Sonnet · build)** — PR #43  
  Goal: correct times; order/marketing text stays out of Inbox.  
  Files: `RegexTransactionParser.kt` (`parseOccurredAt`, gate verbs/`ignoreSignals`).  
  Do: when the alert date equals the IST date it was posted, use the post time and `isTimeUnknown=false` (today: IST midnight); word-bounded money verbs so "Mode of Payment Prepaid … Total Amount ₹N" order mails are not candidates.  
  Accept: same-day date-only fixture keeps post time; earlier-day fixture stays midnight + unknown; prepaid-order fixture → not a candidate.

- [x] **S7 · CSV export gaps (Sonnet · build)** — PR #44  
  Files: CSV exporter, `mobile/docs/csv_export.md`.  
  Do: add `raw_alert_text` (masked by default), `parser_version`, `category_id`, `note`, `tags`, `is_time_unknown`, `possible_duplicate_of_id`, an "include pending" option, and a `card_statements.csv`.  
  Accept: export tests; masking on by default.

- [x] **S8 · Metadata and counterparties (Opus · plan first)** — superseded: folded into P-C1 (#60) + P-C2 (#62) + P-C2b (#63)  
  Goal: keep what alerts carry so merchants, categories and transfers can be filled automatically.  
  Do: per parser plan "D. Metadata storage proposal": extra `captured_alerts` fields (channel, sender, sub-text, group-summary flag, matched pattern id), extracted identifiers (VPA, account mask, IFSC, UTR/RRN, gateway descriptor, raw payee), `counterparties` + identifiers, `transactions.counterpartyId`; auto-fill at capture, learn on user edit, never override user fields; own-account counterparties propose transfers; backfill from stored text.  
  Accept: migration test, capture + backfill tests, sync/web types updated if exposed.

- [x] **S9 · On-device check of parser work (no code unless a bug shows)** — PR #45  
  Do: on an emulator (`-accel off`) post synthetic alerts with `post_test_notifications.sh`: Gmail re-post twice, a Gmail bundle with 2 lines, a statement + repayment pair (after S1–S3). Record results in `docs/canvases/real-user-ux-audit.canvas.tsx`.  
  Accept: one alert per re-post, two candidates from the bundle, statement marked paid.

## P0b · Parsing and identity mapping (Dec 2026 plan)

Spec: [`parsing-identity-plan.md`](../features/parsing-identity-plan.md) (requirements, findings with aggregate counts, design, tests per area). **UI changes must follow the Figma page "Parsing & identity mapping — Dec 2026": https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2196** (frame links in the spec). Work these in the numbered order below, after S5/S8 (both folded in here). Fixtures stay synthetic.

**Owner decisions (2026-12-12)**, details in the spec's [Decisions (2026-12-12)](../features/parsing-identity-plan.md#decisions-2026-12-12):
1. Other people's UPI IDs, phone numbers and account identifiers are stored **in full** in the on-device DB; display and export follow decision 5.
2. Noise alerts (promos, OTPs) are **kept**: stored and flagged noise, hidden from Inbox by default, kept for future analysis.
3. Vague "card" alerts get **no default type and no fallback account**: assign only when the last 4 matches exactly one saved account, custom card or alias; otherwise unassigned + "which account?" prompt (P2), which includes #50's type picker.
4. Account and merchant pickers are filled from the DB, ordered by usage frequency, ties by most recent use, with type-to-filter (new slice P-P1).
5. In the app those identifiers are **shown in full** (no masking, no tap-to-reveal). Every export (CSV, card statements CSV, future/web exports) **asks Masked or Full** before writing; default selection Masked, always asked. Logs, screenshots and repo fixtures stay masked (new slice P-X1).

### Implementation order

1. [x] **P-R1 · Regression corpus + `ParserCorpusTest` (synthetic)** (S · Sonnet build) — PR #54 — depends on: —
2. [x] **P-E1 · Sender registry: DLT prefix normalise, email sender map, trusted senders** (S · Sonnet build) — PR #55 — depends on: —
3. [x] **P-R3 · Noise classifier: package denylist, promo veto; keep noise stored and flagged, hidden from Inbox (decision 2)** (S · Sonnet build) — PR #56 — depends on: P-R1, P-E1
4. [x] **P-E2 · iMobile IMPS email (`a.m./p.m.`) + bank SMS `credited:Rs` / `debited with … & Acct XX credited` (S5 leftover)** (S · Sonnet build) — PR #57 — depends on: P-R1
5. [x] **P-E3 · Wallet `payment of ₹ N to X was successful` / `was paid on <shop>` + per-line gate in Gmail bundles (S5 leftover); non-financial bundle lines kept as noise, not dropped** (S · Sonnet build) — PR #58 — depends on: P-E1
6. [x] **P-N1 · `CounterpartyNameExtractor` + cleanup (payee/payer groups, own-name and issuer rejection)** (M · Sonnet build) — PR #59
7. [x] **P-E4 · Email body vs subject, footer stripping, truncation flag** (M · Sonnet build) — PR #59
8. [x] **P-C1 · Capture metadata: `captured_alerts` columns, `transaction_facts`, backfill (S8 part 1, Room v22); noise flag; counterparty identifiers stored in full** (L · Opus plan first) — PR #60 — depends on: P-N1
9. [x] **P-A1 · `account_identifiers` + matcher order, 3-vs-4 digit + issuer alias (Room v23 migration); vague card: assign only on exactly one identifier match (saved/custom cards, aliases), else unassigned with no `BANK` default or fallback; change `AccountMatcherTest.resolveOrCreateNeverTurnsBankIntoCreditCard` (decision 3)** (L · Opus plan first) — PR #61 — depends on: P-C1
10. [x] **P-C2 · Counterparties + identifiers, autofill at capture, learn on edit, apply to similar (S8 part 2); identifiers stored in full (decision 1)** (L · Opus plan first) — PR #62 — depends on: P-C1
- [x] **P-C2b · Counterparty leftovers: write transaction_facts + backfill, seed OWN_ACCOUNT, merge/split/forget, merchant rules by counterpartyId, apply-to-similar UI (P-C3)** (M · Opus plan first) — PR #63 — depends on: P-C2
11. [x] **P-A4 · Own-transfer proposals (second mask in alert, shared ref, OWN_ACCOUNT counterparty)** (M · Opus plan first) — PR #63 — depends on: P-A1, P-C2
12. [x] **P-R2 · Confidence v2 with stored reasons** (M · Sonnet build) — PR #59
13. [x] **P-U1 · Inbox card: payee, identifier, confidence + why (Figma P5)** (M · Sonnet build) — develop — depends on: P-R2, P-C2  
    The card shows payee, the stored identifier in full, and Medium/Low confidence with a why line from `parseReasons`.
14. [x] **P-P1 · DB-backed account and merchant pickers: saved cards/accounts + custom cards; known merchants and counterparties; ordered by usage frequency, ties by most recent use; type-to-filter (decision 4, spec section F; Figma P2/P5 show the frequency-ordered DB options)** (M · Sonnet build) — PR #63 — depends on: P-A1, P-C2
15. [x] **P-A2 · "Which account is this?" prompt in Inbox (Figma P2), also for vague card alerts with no unique identifier match; includes #50's account type picker; options from the P-P1 frequency-ordered account picker** (M · Sonnet build) — PR #63 — depends on: P-A1, P-P1
16. [x] **P-A3 · Account identifiers screen + issuer alias (Figma P1)** (M · Sonnet build) — PR #63 — depends on: P-A1
17. [x] **P-C3 · Counterparty detail + "Link this UPI ID" sheet, merge/split/forget (Figma P3, P4); linking uses the P-P1 frequency-ordered merchant picker** (M · Opus plan first) — develop — depends on: P-C2, P-P1  
    Settings → Counterparties, detail with identifiers in full, Merge/Split/Forget with undo, and the Inbox Link sheet. The web Counterparties view stays read-only (P-C5).
18. [x] **P-N2 · Display Title Case with acronym keep-list (closes the P2 Title-Case item)** (S · Sonnet build) — PR #59
19. [x] **P-E5 · Info alerts routing: refund initiated, payment failed, mandate, SIP, gift card** (M · Sonnet build) — PR #59
20. [x] **P-C4 · Learn identifiers from statement import (UTR, else amount + IST day + account)** (M · Opus plan first) — develop — depends on: P-C2  
    Matched statement lines add STATEMENT VPA/phone identifiers at confidence 0.5. Misses and identifier conflicts do not learn or merge.
21. [x] **P-C5 · Sync GET counterparties + web Counterparties view (Figma W1)** (M · Sonnet build) — PR #59 — depends on: P-C2  
    Note: `GET /api/v1/counterparties` and `#/counterparties` shipped. Spec tests (`SyncApi` contract + `CounterpartiesView` component test) are still missing.
22. [x] **P-R4 · Teach the parser: local user templates (Figma P6)** (L · Opus plan first) — develop — depends on: P-R2  
    Unmatched Inbox rows can Teach a sender-scoped template. Built-in patterns still win first. Templates stay on the phone. Taught hits stay in Inbox at confidence 0.60.
23. [x] **P-X1 · Export asks Masked or Full (default Masked, always asked) for CSV, card statements CSV and future/web exports; Masked masks third-party VPAs/phones/account numbers and raw text, Full writes as stored; replaces S7's "Show full alert text" checkbox (#44, merged); app shows identifiers in full (decision 5, spec section G; Figma P7 [2140:2226](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2140-2226))** (S · Sonnet build) — PR #59

Order note: P-P1 is new (decision 4) and placed after P-A1 and P-C2, which store the accounts/aliases and counterparties it lists; P-A2 and P-C3 depend on P-P1. The rest of the order is unchanged.

Order note (decision 5): P-X1 is new and appended at 23 so earlier numbers stay the same; it depends on P-C2 and the merged S7 export, so it may be built any time after P-C2.

## P1 · Insights and UX fixes (open review findings, re-checked on main)

- [x] **U1 · Spend bridge corrections (Sonnet · build)** — PR #41  
  Files: `SpendBridgeSheet.kt` (`:191-199`), `MoneyKindTags.kt`, `SpendBridge.kt` (`isOneOff`), web `BridgeCard.svelte`, `spendBridge.ts`, `OverviewView.svelte:100`, parity fixtures.  
  Do: (1) the phone dialog sets a message and a multi-choice list together, so the checkbox list never shows for an auto-flagged one-off and Save pins `one_off`; show the hint another way. (2) Only touch one-off state when the user changed that box (phone and web). (3) Web previous-period figure must pass `hideInvestments`. (4) Auto one-off only for plain spend, not `investment` debits (or change the doc). (5) Put money-kind tags first so the 8-tag cap can't drop them. Add a parity scenario where a row is auto-flagged, with the 3× and ₹5,000 edges and a `not_one_off` row.  
  Accept: unit + parity tests on both sides.

- [x] **U2 · Insight strip rules (Opus · plan first)** — PR #47 (web correction choices split out as U2b)  
  Files: `InsightStrip.kt`, web `insightStrip.ts`, `InsightStrip.svelte`, `HomeFragment.kt:292`, parity tests.  
  Do: recurring uses only the trailing run of gaps (one missed month or extra purchase must not disable it); "next" for monthly/quarterly/yearly uses calendar months/years, and a charge a day late does not vanish; "new habit" means no gross spend in the full comparison period(s) and ≥3 distinct IST days; web correction on a habit/recurring row offers the same choices as the phone (not one-tap "This is a transfer"); phone insight dates format in IST; fix "Picks 3-5" KDoc to 0-5; parity tests compare the next-expected date.  
  Accept: scenarios for each case pass on phone and web.

- [x] **U2b · Web insight corrections match the phone (Sonnet · build)** — PR #59
  Files: web `InsightStrip.svelte`, `BridgeCard.svelte` (reuse its money-kind choices).  
  Do: a habit/recurring/change row offers the phone's choices (own transfer, investment, one-off, split payback, change category) instead of the one-tap "This is a transfer"; keep Undo via the store toast.  
  Accept: component test or `npm run check` plus a manual check against the phone Sync server.

- [x] **U3 · Inbox polish (Sonnet · build)** — PR #42  
  Do: "N left" counts cards after the one on screen; one-line hint for filter chips; Inbox date windows (Today / This month) use IST, not the device zone (`NotificationsViewModel.kt:479`, `NotificationsFragment.kt:627`).  
  Accept: unit test for count and IST windows.

- [x] **U4 · Editable card activity (Sonnet · build)** — PR #46  
  Do: card detail activity rows open the same edit dialog as Home (category, note, delete with undo); allow loading more than 50 (`CardDetailViewModel` `ACTIVITY_LIMIT`, `CardDetailActivityAdapter` not clickable).  
  Accept: tap → edit → saved via LWW path.

- [x] **U5 · Resolve possible duplicates (Sonnet · build)** — PR #48  
  Do: on a flagged row, "Not a duplicate" (clears flag) and "Same as …" (soft-deletes this row, with undo). Never auto-merge.  
  Accept: repository tests; spend totals update.

- [x] **U6 · Credit utilization target (Opus · plan first)** — PR #49  
  Per [`feature-credit-utilization-awareness.md`](../features/feature-credit-utilization-awareness.md) (shipped): per-card `utilizationTargetPercent` (default 30 when a limit exists), pill on the account tile, row on card detail, Sync + web mirror, migration backfill.

## P1b · Review of 2026-12-31 (next slice)

Source: emulator and code review of `develop` @ `14b6c36`. The five parser findings were reproduced in a JVM test before planning. One branch (`feat/review-dec31-fixes`), one PR into `develop`. Fixtures stay synthetic.

- [x] **R1 · Parser and noise** — PR #77 · `-P` promo senders are noise; hard promo wording from a trusted bank is noise only with no account mask and no completed payment (B1); SBI card spend uses channel `CARD` (B2); ICICI NEFT credit and Axis UPI/P2M debit parse (B3); trusted-bank Devanagari or foreign-currency alerts stay in Inbox as unparsed instead of being dropped.
- [x] **R2 · Inbox review** — PR #77 · card view never says "All caught up" while unparsed alerts wait; counts agree (B4); bank-message link not clipped (B6); "Unread" renamed "Needs teaching"; chip rows show a scroll fade (B8).
- [x] **R3 · Insets and teaching** — PR #77 · bottom insets on first run and Teach Parser (B5); Teach Parser splits on `/`, `-`, `:` (B9).
- [x] **R4 · Visuals** — PR #77 · adaptive launcher icon and bank monograms (B7); calmer month card in dark mode; Spends filter fade; gear icon for Settings on Home.

Left out on purpose: bulk triage (compact view already has multi-select), recurring/EMI detection, app lock, foreign-currency amounts, Hindi parsing, backup (P2-B1), splits (P2-I2). ICICI and Axis formats come from synthetic review samples; check them against real alerts.

## P2 · Deferred (pick only when Harsh asks or P0/P1 are done)

P0/P1/P0b are done, so these are in scope. Work the first unchecked slice. Sample-blocked items wait for redacted samples from Harsh.

- [x] Title-Case merchant names (parser plan A leftover) — closed by P-N2 (#59): display-only Title Case; stored merchant keys stay unchanged.
- [x] **P2-I1 · Selected-set (several cards) insights scope (Opus · plan first)** — develop — depends on: insights slices 1–3  
  Home and web Overview can scope insights to two or more approved accounts. Combined still includes cash and unapproved-account rows; Selected keeps only those accounts and drops cash. Default period is calendar month (no mixed card cycles). Phone chips are multi-select; web has Several accounts checkboxes. Choice persists locally, not synced. Combined and one-account stay as they were.
- [ ] **P2-I2 · "Split with friends" insight action (Sonnet · build)** — depends on: P2-I1  
  Spec: spending-insights "Missing or wrong". From a spend row, mark a later credit as a split payback for that purchase (or tick the existing `split_payback` kind) with undo. No auto-link of paybacks yet.
- [ ] **P2-I3 · Parser proposes own-transfer / investment / split-payback (Opus · plan first)** — depends on: P-A4  
  Spec: spending-insights "Missing or wrong". The parser may propose those kinds; the user still confirms. Do not auto-file a proposed kind as spend exclusion without review unless an existing auto-approve rule already covers it.
- [ ] **P2-I4 · Statement cost history and combined cost line (Sonnet · build)** — depends on: 6b-2  
  Spec: spending-insights "Missing or wrong". Show more than the latest statement's cost, and a combined (all cards) cost line. A re-import still overwrites that statement's summary.
- [ ] **P2-I5 · Link cashback to the purchase that earned it (Opus · plan first)** — depends on: P2-I2  
  Spec: spending-insights "Missing or wrong". Flag only; never auto-merge. User can confirm or undo the link.
- [ ] HDFC annual/late fee and other slice fee lines — blocked: need redacted samples from Harsh first.
- [ ] **P2-R1 · Refund ↔ original debit linking and reverse reconciliation (Opus · plan first)**  
  Notification rows with no statement line. Flag only; never auto-merge.
- [ ] More statement PDF formats (M3) and more issuers' notification formats; both need redacted samples from Harsh first.
- [ ] **P2-B1 · Encrypted backup / restore (M4) (Opus · plan first)**  
  Keep `allowBackup=false`. CSV remains the unencrypted portability path.
- [x] CSV restore of a Ftracker ledger export (merge, skip existing ids) — PR #71.
- [ ] **P2-P1 · Statement import and older-month browsing without the web dashboard (Opus · plan first)**
- [ ] **P2-D1 · Due-reminder reliability under Doze (exact alarm or WorkManager) (Sonnet · build)**
- [ ] **P2-E1 · Per-category reward rate editor; move CSV export out of the Inbox overflow (Sonnet · build)**
- [x] Display formatting without `Double` in `MoneyFormats` (cosmetic; storage is already `Long` paise).
- [ ] **P2-UI1 · "Open my UPI app" hand-off on Record payment (Sonnet · build)** — blocked: no UPI integration yet; pick only when Harsh asks.  
  Opens the UPI app with nothing filled in; Ftracker never moves money. Figma: "Later / TODO" section of the Revamp v3 pages.
