# Parsing and identity mapping plan (Dec 2026)

Status: plan only, nothing here is shipped · checked against `main` @ `f3f6f9e` (after PR #53, Room v21) · 2026-12-12  
Audience: implementing agents and Harsh  
Supersedes: pending.md **S8** (folded in as P-C1 and P-C2) and the **S5** leftovers (folded in as P-E2 and P-E3). Builds on [`parser-accuracy-plan.md`](parser-accuracy-plan.md) section D (metadata proposal).  
UI: Figma page **"Parsing & identity mapping — Dec 2026"** in the redesign file: https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2196 (frame links in each area below).

**Privacy.** The findings come from Harsh's real app CSV exports and statements, which stay off the repo. This doc keeps only **aggregate counts** and **synthetic shapes**: card `••••1357`, account `XX2468`, `asha.test@okaxis`, `Test Merchant`, `SAMPLE CO PVT LTD`, IFSC `SAMP0001234`, refs `600000001357`. Never paste real alert text, names, VPAs, digits or amounts into code, fixtures, Figma or docs ([`privacy-fixtures`](../../.cursor/rules/privacy-fixtures.mdc)).

## Evidence base

| Source | What it gives | Limits |
| --- | --- | --- |
| App CSV export, 12 Dec (206 rows: 71 transactions + 135 unmatched alerts), captured up to 8 Dec | primary source | captured by a build **before** #39–#53 and before S7, so transaction rows have **no raw alert text**; only the 135 unmatched rows have text |
| Two older exports (28 Nov: 233 rows; early Nov: 103 rows) | before/after comparison | same build family |
| Replay of every unmatched alert through `RegexTransactionParser` on `main` @ `f3f6f9e` (local, uncommitted scratch test) | what #39–#53 already fixed | text-only replay: no listener, no bundle split, no account matching |
| SBI savings statement extraction (267 lines) and slice credit-card statements (4 months, 182 lines) | how statements name counterparties | PDFs parsed by local scripts, not by the web importer |

### What improved since the 28 Nov export (and #39–#53)

- The phantom "AXIS ••••5678" card is gone from the ledger (18 rows removed by the user; the parser no longer forces AXIS since H3/#33). 7 transactions still carry `AXIS` as source bank on a non-Axis account (captured before the fix).
- Replaying the 135 unmatched alerts on `main`: **23 now parse as transactions and 2 as statements; 110 still produce nothing.** On the 28 Nov set: 32 transactions + 14 statements (S1 statements work: all 14 bill alerts parse).
- Patterns that now catch them: `hdfc-card-spent-on` 9, `card-issuer-repayment-received` 5, `sbi-neft-credit-email` 4, `received-from-deposited-in-bank` 2, `hdfc-credit-card-debit` 2, `cc-billpay-debit` 1.
- Of those 23 new parses: 8 have no card/account digits, 5 have no payee, 19 have no reference. Most are **twins** of a row already in the ledger (SMS vs email), so they lean on dedupe and reference matching.

### Still broken (12 Dec export)

| Gap | Rows |
| --- | --- |
| Transactions with no account | 23 of 71 (14 chat-app cashback, 9 SMS/UPI-app repayments and credits) |
| Transactions with no payee | 27 of 71 |
| Payee stored in ALL CAPS / all lower | 19 / 1 |
| Own-account transfers typed as income (IMPS credits from own other bank) | 6; `transfer_counterparty_account_id` set on 0 of 71 |
| Transactions with a reference | 25 of 71 (22 are 12-digit UTR/IMPS/RRN) |
| Unmatched that are still "financial candidates" after replay | 90 of 110 (chat promos 29, email 39, SMS 19, other 3) |

## Identifier shapes found (counts: rows / unique texts in the 135 unmatched alerts)

| Shape (synthetic) | Rows / unique | Notes |
| --- | --- | --- |
| Card `XX1357`, `xx1357`, `**1357` | 21 / 16 | SMS and email |
| Card `XXXX-1357` | 5 / 3 | bill-app statements |
| `Card 1357` / `card ending 1357` / `••1357` | 9 / 9, 2, 2 | issuer SMS, gateway emails |
| Account, **3-digit** mask `A/c XX468` | 9 / 9 | one bank's SMS |
| Account, 4-digit mask `Account XXXX2468` | 14 / 9 | the **same** bank's email for the same account |
| Second own account in one alert `& Acct XX468 credited` | 5 / 5 | own-transfer evidence |
| IMPS ref / UTR / RRN labels | 5 / 4 / 3 | plus 26 rows with a bare 12-digit number |
| Transaction ID / Order ID labels | 12 / 20 | order ids are not bank refs |
| IFSC `SAMP0001234` | 4 | NEFT credit emails |
| Gateway descriptor `RAZ*`, `RSP*`, `PYU*` | 5 | |
| Payer "Sent by / received from NAME" | 23 / 17 | |
| Payee "to / towards / paid to NAME" | 62 / 45 | includes promo text; needs anchored patterns |
| UPI VPA in alert text | 2 / 1 | **alerts rarely carry VPAs**; statements do |
| Mobile-number VPA | 0 | statements carry it (below) |
| NEFT `Info NEFT-IN…-NAME` / salary `INF*INFT*…*SAL` | 4 | name is cut to a few letters |
| Zero-width joiner inside amounts | 5 / 4 | already stripped since H3 |
| Email bodies over 1,000 chars (notification truncation) | 38 | footers dominate |
| SMS DLT sender headers | 28 SMS rows under 13 headers for 4 senders | one bank shows up as `BP-`, `VA-`, `AX-`, `AD-`, `JD-`, `JX-`… prefixes |

**Statements.** SBI savings: 243 of 267 lines are UPI narrations of the shape `UPI/DR/600000001357/TESTMERC/SBIN/asha.test@ok/UPI`, 255 carry a 12-digit UTR, 237 a 4-letter bank code, **47 a 10-digit mobile number** (phone VPA, often truncated), 4 a visible `@` handle, 11 NEFT, 9 IMPS, 7 ATM/POS. slice card: 182 lines, 122 UPI, 3 card, 57 unlabeled; 125 spends, 42 refunds/repayments, 15 cashback; 62 distinct names (13 all-caps); **no VPA or UTR**, so slice lines can only be reconciled by amount + date + name.

**Takeaway.** Alerts give *card/account masks* and *names*; bank statements give *UTRs, bank codes and (partial) VPAs/phones*. Counterparty identity therefore has to be learned by joining the two (by UTR when the alert has one, else amount + IST day + account) and from user confirmations.

---

## A. Email alert parsing (P-E*)

### Requirements
- As Harsh, when a bank or wallet emails me an alert, it lands in Inbox as one transaction with the right account, payee and reference, even if Gmail also shows a bundle or re-posts it.
- Acceptance:
  - Each email family in the table below → one candidate with amount, type, account digits (when present), payee, reference.
  - A Gmail "N new messages" bundle never produces a candidate for a non-financial line (work email, promos) and never stores those lines.
  - Footers ("If you are unable to view…", T&C, "Call … for dispute") never feed the payee.
  - Sender decides the bank before the body does; an unknown sender with a bank name in the body gets lower confidence.

### Findings (12 Dec export, after replay on main)
- Email apps: 67 unmatched rows (61 Gmail, 6 Outlook), 39 still financial candidates with no parse.
- Families still failing (rows): one bank's iMobile IMPS email (10, needs `a.m./p.m.` and "payment of Rs N towards NAME"), wallet "Your payment of ₹ N to Test Merchant was successful" / "Rs N was paid on <shop>" (7 incl. bundle lines), Gmail bundles (5 rows, 2–4 lines each), gateway refund / payment-failed / RRN-for-refund mails (5), broker withdrawal and SIP mails (3), gift-card received (2), ride receipt (2), issuer promo mentioning `Card XX1357` (2), work-mail duplicates via Outlook (6).
- Sender titles seen: bank alert mailboxes (`InstaAlerts`, `customernotification@…`, `neftinfo…`), issuer app name, wallet name, gateway "Payments".

### Design and plan
- **Sender registry** (`core/transactions/SenderRegistry.kt`, no DB): normalise SMS DLT headers by dropping the 2-letter operator prefix and `-S/-T/-P` suffix (`XX-HDFCBK-S` → `HDFCBK`); map email sender display names/addresses to `bankCode` + `channelKind` (EMAIL). Allowlist decides *trusted* senders; chat apps are never trusted for bank code.
- **Body vs subject**: for email, parse `title` (subject) and body separately; prefer body fields, fall back to subject for amount + direction (slice-style subjects). Keep the existing bundle split (`NotificationBundle`) and add a per-line financial gate so non-financial lines are dropped, not stored.
- **Footer stripping**: cut at known footer markers before matching (`If you are unable to view`, `*Terms`, `Call … for dispute`, `This is a system generated`, `________`). Set `isTruncated` when text ends at the notification limit.
- **Info alerts** (refund initiated, payment failed, mandate request, SIP, gift card, order cancelled): a new `AlertKind.INFO` result → stored as unmatched with `dismissed` state "Info" (no Inbox card), linkable later (refund ↔ debit is P2).
- No Room change for E1–E3; E5 reuses `captured_alerts` columns from P-C1.

### Tests
- Unit: `RegexTransactionParserTest` synthetic fixtures per family, e.g. `online IMPS payment of Rs. 1,234.00 towards SAMPLE USER on Dec 12, 2026 at 04:44 p.m. from your Test Bank Savings Account XXXX2468. The Transaction ID is 600000002468`; `Your payment of ₹ 123.4 to Test Merchant Private Limited was successful`; footer-poisoned body → payee stays "Test Merchant".
- `SenderRegistryTest`: 6 DLT prefix variants → one bank; unknown sender → null.
- `NotificationBundleTest`: bundle with a financial line + a work-mail line → 1 input.
- Emulator e2e: add the synthetic shapes to `mobile/docs/post_test_notifications.sh` (Gmail package spoof as today), check uiautomator dump + DB.
- Web: none (no API change).

### UI
- Inbox card shows source + sender (P5): [2137:2287](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2287).

## B. Parser robustness (P-R*)

### Requirements
- Every candidate carries a confidence and the reasons behind it; low-confidence rows never auto-approve.
- Promos, shipping and chat messages don't become Inbox cards.
- When an alert can't be parsed, I can teach the app once (locally) and similar alerts parse next time.
- Any parser change is checked against a corpus of every known shape.

### Findings
- 90 of 110 still-unparsed alerts pass the money gate: 29 chat-app promos, 14 shipping mails were correctly rejected but 2 assistant-app messages and many promos were not.
- Confidence today is a sum of bonuses; 14 of 71 transactions sit at 0.67 (chat cashback), and nothing records *why*.
- 38 email rows are truncated by the notification; 5 bundle rows mix unrelated mails.

### Design and plan
- **Regression corpus** `mobile/app/src/test/resources/parser-corpus/*.jsonl` (synthetic): one line per shape with expected type, amount, bank, digits length, payee, reference kind, `kind` (tx/statement/info/noise). `ParserCorpusTest` runs all. A **local-only** replay harness (not committed) can point at a private export to print aggregates, like the one used for this plan.
- **Confidence v2**: `ParseConfidence(score, reasons: Set<Reason>)` with reasons `TRUSTED_SENDER`, `SENDER_BANK_MISMATCH`, `DIGITS_PRESENT`, `DIGITS_3`, `PAYEE_FROM_PATTERN`, `PAYEE_CLEANED`, `REFERENCE`, `GENERIC_PATTERN`, `CHAT_SOURCE`, `TRUNCATED`. Bands: High ≥0.85, Medium 0.65–0.85, Low <0.65. Stored in `captured_alerts.parseReasons` (P-C1).
- **Noise classifier**: package denylist (shopping, food, assistant apps unless a bank sender is in the title), promo signals (`offer`, `get ₹N`, `voucher`, `wishes`, `Order #`, `shipped`) that veto unless an account mask or bank sender is present. Noise is dropped, not stored (keeps privacy).
- **Teach the parser** (local learning loop): from an unmatched alert the user taps spans (amount, direction, account, payee, ref); the app saves a `user_alert_templates` row (sender, a tokenised template with slots, created by user). Matching runs after built-in patterns. Never uploaded; optional "copy synthetic sample" for a bug report.

### Tests
- `ParserCorpusTest` (≥1 line per pattern + the new families + 10 noise lines); `ParseConfidenceTest` bands and reasons; `NoiseClassifierTest`; `UserTemplateMatcherTest` (slot extraction, sender scoping); Room migration test for `user_alert_templates`; androidTest for the teach flow.

### UI
- Teach the parser: [2137:2311](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2311). Confidence chip + "why" line on the Inbox card: [2137:2287](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2287).

## C. Own-account and card resolution by last 4 / masks (P-A*)

### Requirements
- An alert lands on my account whatever mask it uses (`XX468`, `XXXX2468`, `ending 2468`, `••2468`, `Card 2468`), across SMS, email and issuer apps.
- A co-branded card (issuer app vs partner bank) is one account.
- When digits are ambiguous, Inbox asks me once and remembers.
- Money between my own accounts is a transfer, not income or spend.

### Findings
- Same account seen as a 3-digit SMS mask (9 rows) and a 4-digit email mask (9 unique) → S4's suffix rule covers it only while one candidate exists.
- 5 alerts name a **second** own account (`& Acct XX468 credited`); 6 IMPS credits on the receiving side are typed CREDIT; 0 transfers linked.
- One card appeared under two issuers (18 rows, now cleaned up by hand); 7 rows still carry the wrong source bank.
- 23 of 71 transactions have no account (mostly digitless chat cashback and issuer repayments).

### Design and plan
- **`account_identifiers`** table (Room v22, with P-C1): `(id, accountId FK, idType LAST4|MASK3|ISSUER_ALIAS|SENDER|VPA|IFSC, value, source PARSER|USER|MERGE, createdAt, updatedAt, deletedAt)`, unique `(idType, value, accountId)`. Backfill one `LAST4` per account; merges (S4) add `ISSUER_ALIAS` (`SLICE:1357` → the card).
- `AccountMatcher` order: exact identifier → issuer alias → 4-digit suffix → 3-digit suffix (unique) → single account for bank+kind → **ambiguous** (≥2) → ask. Never create a new account when an identifier match exists under another bank code.
- **Ambiguity prompt**: candidate stays in Inbox with `accountChoiceIds`; choosing one optionally saves a `MASK3`/`SENDER`-scoped identifier.
- **Own transfers**: (1) a second account mask in the same alert, (2) same UTR/IMPS ref on a debit and a credit across own accounts (S4 rule), (3) counterparty = an `OWN_ACCOUNT` counterparty (P-C2) or own-name alias → propose `TRANSFER` with `transferCounterpartyAccountId`; user confirms in Inbox.
- Web: accounts payload gains `identifiers[]` (read-only).

### Tests
- `AccountMatcherTest`: 3↔4 digit, two accounts sharing 3 digits → ambiguous, issuer alias, identifier beats bank code. Repository test: "& Acct XX468 credited" → TRANSFER proposal. Migration v21→v22 test with backfill. Emulator: post a synthetic 3-digit SMS + 4-digit email for one account → one account, one transfer pair.

### UI
- Alias management: [2137:2197](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2197). Which account is this?: [2137:2222](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2222).

## D. Receiver/payer name extraction (P-N*)

### Requirements
- The payee (or payer) shown is the real counterparty, readable, never boilerplate, never my own name, never an issuer name.
- Acceptance: corpus payee accuracy ≥95% on synthetic fixtures; no payee contains a date, ref, URL or footer word.

### Findings
- 27 of 71 transactions have no payee; 19 are ALL CAPS; NEFT credits cut names to a few letters; gateway prefixes on 5 alerts; "to/towards NAME" appears in 62 alert rows but half are promo text.
- Name shapes: `to NAME`, `towards NAME`, `paid to NAME`, `at NAME`, `by NAME` (credits), `Sent by: NAME`, `from NAME`, `Info NEFT-IN<ref>-NAME`, `INF*INFT*<ref>*SAL`, `Paid to\nNAME` (wallet body tables).

### Design and plan
- Every pattern exposes `payeeGroup` or `payerGroup`; a shared `CounterpartyNameExtractor` handles the labelled forms above for generic patterns.
- `MerchantNames.clean`: strip gateway prefixes (exists), legal suffixes for matching only, trailing truncation stubs, NEFT ref noise; reject if it matches own-name aliases, the issuer, or stop phrases.
- Keep `merchantRaw` (P-C1) so cleanup can be re-run and learned from.
- **Title Case decision**: display-only Title Case with an acronym keep-list (`HDFC`, `UPI`, `IRCTC`, `PVT`, `LTD` → `Pvt`, `Ltd`), never applied when the user typed the name; stored value unchanged (keys and rules are already case-insensitive). Resolves the P2 item.

### Tests
- `CounterpartyNameExtractorTest` per shape; `MerchantNamesTest` (title case keep-list, own-name rejection); corpus payee assertions; web `formatName` parity test if web shows the same display string.

### UI
- Payee line on the Inbox card: [2137:2287](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2287).

## E. Counterparty identity mapping (P-C*, folds in S8)

### Requirements
- A VPA, bank account mask + IFSC, phone VPA, gateway descriptor or name alias maps to one person or merchant, and new transactions fill that name and category automatically.
- I can confirm "this UPI ID is Asha Test", see all identifiers for a counterparty, merge two, split one, and forget identifiers.
- User-entered fields are never overwritten.

### Findings
- Alerts rarely carry VPAs (1 unique); bank statements do (partial `@` handles on 4 lines, phone numbers on 47, UTR on 255). The join key between them is the UTR (12 digits) on 22 of 71 transactions; the rest need amount + IST day + account.
- Credit-card statements carry only names (62 distinct, no VPA/UTR).
- Payer names (NEFT/IMPS) appear on 23 alert rows; own-name appears as payer on own transfers.

### Design and plan (Room v22, one migration with P-A1)
- **P-C1 capture metadata** (was S8 part 1): `captured_alerts` + `channelKind`, `senderId`, `subText`, `isGroupSummary`, `matchedPatternId`, `parseReasons`; `transaction_facts` 1:1 (`merchantRaw`, `payerName`, `payeeVpa`, `payeeAccountMask`, `payeeIfsc`, `payerVpa`, `payerAccountMask`, `referenceKind`, `utr`, `rrn`, `orderId`, `gatewayDescriptor`, `fieldSourceJson`). Backfill from `captured_alerts.normalizedText` (extractor only).
- **P-C2 counterparties**: `counterparties(id, kind PERSON|MERCHANT|OWN_ACCOUNT|ISSUER|BILLER|WALLET, displayName, defaultCategoryId, ownAccountId, timestamps, deletedAt)`, `counterparty_identifiers(id, counterpartyId, idType VPA|PHONE|ACCOUNT_MASK_IFSC|GATEWAY|NAME_ALIAS|MID, normalizedValue, source PARSER|USER|STATEMENT, confidence, lastSeenAt)` unique `(idType, normalizedValue)`; `transactions.counterpartyId` (SET_NULL). Seed OWN_ACCOUNT rows from accounts.
- **Lookup order at capture**: VPA > phone > account mask + IFSC > gateway + cleaned name > name alias. Hit → fill payee/category as AUTOFILL. Miss → create a *pending* counterparty only after the user approves the row.
- **Learning**: user edits payee → add NAME_ALIAS + any identifiers on that row; "Apply to N similar" over past rows. Statement import (P-C4): for a matched line (UTR, else amount + day + account), add STATEMENT-sourced VPA/phone identifiers to the row's counterparty at lower confidence; never auto-merge two counterparties.
- **Merge/split/forget**: merge moves identifiers and `transactions.counterpartyId` with undo; split moves chosen identifiers to a new counterparty; forget soft-deletes identifiers (privacy).
- **Rules**: merchant rules can target a counterparty id, not only a name substring.
- **Sync/web (P-C5)**: `GET /api/v1/counterparties` (+identifiers, masked VPAs by default) and `counterpartyId` on transactions; read-only in v1. Web Counterparties view.
- Privacy: everything local; third-party VPAs/phones masked in UI by default and in CSV unless "include sensitive identifiers".

### Tests
- Migration v21→v22 (`MigrationTestHelper`), backfill test; `CounterpartyResolverTest` priority order and "never override USER"; repository tests for learn-on-edit and apply-to-similar; statement-learning test with a synthetic SBI-style narration `UPI/DR/600000001357/TESTMERC/SAMP/asha.test@ok/UPI`; merge/split/forget with undo; Sync GET contract test (`SyncApi`); web `syncClient` types + `CounterpartiesView` component test; emulator: post two synthetic alerts with the same VPA → second fills the name.

### UI
- Counterparty detail: [2137:2241](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2241). Link this UPI ID: [2137:2269](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2269). Web Counterparties: [2137:2343](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2343).

---

## Slices (in order)

Sizes: **S** ≤1 day Sonnet build · **M** 1–3 days · **L** Opus plan-then-build. Each slice is one branch/PR per [`pending.md`](../planning/pending.md) workflow.

| # | Slice | Size | Depends on |
| --- | --- | --- | --- |
| 1 | **P-R1** Regression corpus + `ParserCorpusTest` (synthetic) | S | — |
| 2 | **P-E1** Sender registry (DLT prefix normalise, email sender map, trusted senders) | S | — |
| 3 | **P-R3** Noise classifier (package denylist, promo veto, drop not store) | S | P-R1 |
| 4 | **P-E2** Bank iMobile IMPS email (`a.m./p.m.`) + bank SMS "credited:Rs" and "debited with … & Acct XX credited" (S5 leftover) | S | P-R1 |
| 5 | **P-E3** Wallet "payment of ₹ N to X was successful" / "was paid on <shop>" + per-line gate in bundles | S | P-E1 |
| 6 | **P-N1** `CounterpartyNameExtractor` + cleanup (payee/payer groups, own-name and issuer rejection) | M | P-R1 |
| 7 | **P-E4** Email body vs subject, footer stripping, truncation flag | M | P-E1 |
| 8 | **P-C1** Capture metadata (`captured_alerts` cols, `transaction_facts`, backfill) — was S8 part 1 | L | P-N1 |
| 9 | **P-A1** `account_identifiers` + matcher order (same v22 migration as P-C1) | L | P-C1 |
| 10 | **P-C2** Counterparties + identifiers, autofill at capture, learn on edit, apply to similar — was S8 part 2 | L | P-C1 |
| 11 | **P-A4** Own-transfer proposals (second mask in alert, shared ref, OWN_ACCOUNT counterparty) | M | P-A1, P-C2 |
| 12 | **P-R2** Confidence v2 with reasons (stored) | M | P-C1 |
| 13 | **P-U1** Inbox card: payee, identifier, confidence + why (Figma P5) | M | P-R2, P-C2 |
| 14 | **P-A2** "Which account is this?" prompt (Figma P2) | M | P-A1 |
| 15 | **P-A3** Account identifiers screen + issuer alias (Figma P1) | M | P-A1 |
| 16 | **P-C3** Counterparty detail + "Link this UPI ID" sheet, merge/split/forget (Figma P3, P4) | M | P-C2 |
| 17 | **P-N2** Display Title Case with keep-list (closes P2 item) | S | P-N1 |
| 18 | **P-E5** Info alerts routing (refund initiated, failed, mandate, SIP, gift card) | M | P-C1 |
| 19 | **P-C4** Learn identifiers from statement import (UTR / amount+day join) | M | P-C2 |
| 20 | **P-C5** Sync GET counterparties + web Counterparties view (Figma W1) | M | P-C2 |
| 21 | **P-R4** Teach the parser (local templates, Figma P6) | L | P-R2 |

## Open questions for Harsh
- Vague "card" alerts: keep defaulting to bank account (today) or credit card?
- Should third-party VPAs/phones be stored at all, or only hashed + masked?
- OK to drop noise alerts entirely (not stored), or keep them 7 days for debugging?
