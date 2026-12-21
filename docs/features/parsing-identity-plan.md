# Parsing and identity mapping plan (Dec 2026)

Status: implementation in progress · shipped through P-C5 on `main` @ `5328b61` (#74): P-R1 (#54), P-E1 (#55), P-R3 (#56), P-E2 (#57), P-E3 (#58), P-N1/P-E4/P-R2/P-N2/P-E5/P-C5/P-X1/U2b (#59), P-C1 (#60), P-A1 (#61), P-C2 (#62), P-C2b/P-A4/P-P1/P-A2/P-A3 (#63). P-U1 shipped on `develop`. Still open: P-C3 phone UI, P-C4, P-R4. Checked 2026-12-21.
Audience: implementing agents and Harsh  
Decisions: owner decisions of 2026-12-12 recorded in [Decisions (2026-12-12)](#decisions-2026-12-12) · supersedes: pending.md **S8** (folded in as P-C1 and P-C2) and the **S5** leftovers (folded in as P-E2 and P-E3). Builds on [`parser-accuracy-plan.md`](parser-accuracy-plan.md) section D (metadata proposal).  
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
  - A Gmail "N new messages" bundle never produces a candidate for a non-financial line (work email, promos) and never shows those lines in Inbox (they are kept, flagged noise, for analysis).
  - Footers ("If you are unable to view…", T&C, "Call … for dispute") never feed the payee.
  - Sender decides the bank before the body does; an unknown sender with a bank name in the body gets lower confidence.

### Findings (12 Dec export, after replay on main)
- Email apps: 67 unmatched rows (61 Gmail, 6 Outlook), 39 still financial candidates with no parse.
- Families still failing (rows): one bank's iMobile IMPS email (10, needs `a.m./p.m.` and "payment of Rs N towards NAME"), wallet "Your payment of ₹ N to Test Merchant was successful" / "Rs N was paid on <shop>" (7 incl. bundle lines), Gmail bundles (5 rows, 2–4 lines each), gateway refund / payment-failed / RRN-for-refund mails (5), broker withdrawal and SIP mails (3), gift-card received (2), ride receipt (2), issuer promo mentioning `Card XX1357` (2), work-mail duplicates via Outlook (6).
- Sender titles seen: bank alert mailboxes (`InstaAlerts`, `customernotification@…`, `neftinfo…`), issuer app name, wallet name, gateway "Payments".

### Design and plan
- **Sender registry** (`core/transactions/SenderRegistry.kt`, no DB): normalise SMS DLT headers by dropping the 2-letter operator prefix and `-S/-T/-P` suffix (`XX-HDFCBK-S` → `HDFCBK`); map email sender display names/addresses to `bankCode` + `channelKind` (EMAIL). Allowlist decides *trusted* senders; chat apps are never trusted for bank code.
- **Body vs subject**: for email, parse `title` (subject) and body separately; prefer body fields, fall back to subject for amount + direction (slice-style subjects). Keep the existing bundle split (`NotificationBundle`) and add a per-line financial gate so non-financial lines never become candidates; they are still stored as `captured_alerts` rows flagged **noise**, hidden from Inbox (decision 2).
- **Footer stripping**: cut at known footer markers before matching (`If you are unable to view`, `*Terms`, `Call … for dispute`, `This is a system generated`, `________`). Set `isTruncated` when text ends at the notification limit.
- **Info alerts** (refund initiated, payment failed, mandate request, SIP, gift card, order cancelled): a new `AlertKind.INFO` result → stored as unmatched with `dismissed` state "Info" (no Inbox card), linkable later (refund ↔ debit is P2).
- No Room change for E1–E3; E5 reuses `captured_alerts` columns from P-C1.

### Tests
- Unit: synthetic fixtures in `EmailAlertParsingTest` and `ParserCorpusTest` cover the iMobile IMPS credit/debit emails and the bank SMS shapes; timestamp cases pin PM, midnight, noon, invalid meridiem hours, and time-before-date. The wallet and footer cases remain for P-E3/P-E4.
- `SenderRegistryTest`: 6 DLT prefix variants → one bank; unknown sender → null.
- `NotificationBundleTest`: bundle with a financial line + a work-mail line → 1 input.
- Emulator e2e: add the synthetic shapes to `mobile/docs/post_test_notifications.sh` (Gmail package spoof as today), check uiautomator dump + DB.
- Web: none (no API change).

### UI
- Inbox card shows source + sender (P5): [2137:2287](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2287).

## B. Parser robustness (P-R*)

### Requirements
- Every candidate carries a confidence and the reasons behind it; low-confidence rows never auto-approve.
- Promos, OTPs, shipping and chat messages don't become Inbox cards, but they are **kept**: stored and flagged as noise, hidden from Inbox by default, kept for future analysis (decision 2).
- When an alert can't be parsed, I can teach the app once (locally) and similar alerts parse next time.
- Any parser change is checked against a corpus of every known shape.

### Findings
- 90 of 110 still-unparsed alerts pass the money gate: 29 chat-app promos, 14 shipping mails were correctly rejected but 2 assistant-app messages and many promos were not.
- Confidence today is a sum of bonuses; 14 of 71 transactions sit at 0.67 (chat cashback), and nothing records *why*.
- 38 email rows are truncated by the notification; 5 bundle rows mix unrelated mails.

### Design and plan
- **Regression corpus** `mobile/app/src/test/resources/parser-corpus/*.jsonl` (synthetic): one line per shape with expected type, amount, bank, digits length, payee, reference kind, `kind` (tx/statement/info/noise). `ParserCorpusTest` runs all. A **local-only** replay harness (not committed) can point at a private export to print aggregates, like the one used for this plan.
- **Confidence v2**: `ParseConfidence(score, reasons: Set<Reason>)` with reasons `TRUSTED_SENDER`, `SENDER_BANK_MISMATCH`, `DIGITS_PRESENT`, `DIGITS_3`, `PAYEE_FROM_PATTERN`, `PAYEE_CLEANED`, `REFERENCE`, `GENERIC_PATTERN`, `CHAT_SOURCE`, `TRUNCATED`. Bands: High ≥0.85, Medium 0.65–0.85, Low <0.65. Stored in `captured_alerts.parseReasons` (P-C1).
- **Noise classifier**: package denylist (shopping, food, assistant apps unless a bank sender is in the title), promo signals (`offer`, `get ₹N`, `voucher`, `wishes`, `Order #`, `shipped`) that veto unless an account mask or bank sender is present. Noise is **kept, not dropped** (decision 2): stored in `captured_alerts` with a noise flag (`kind = NOISE` / `isNoise`, plus `noiseReason`), never shown in Inbox by default, excluded from ledger, totals and CSV transaction rows, and kept for future analysis (no automatic expiry). A hidden "Noise" filter can list them later for debugging.
- Noise storage: before P-C1 adds `captured_alerts` columns, P-R3 may use the existing unmatched/`dismissed` state marked as noise; P-C1 then gives noise its own column.
- **Teach the parser** (local learning loop): from an unmatched alert the user taps spans (amount, direction, account, payee, ref); the app saves a `user_alert_templates` row (sender, a tokenised template with slots, created by user). Matching runs after built-in patterns. Never uploaded; optional "copy synthetic sample" for a bug report.

### Tests
- `ParserCorpusTest` (≥1 line per pattern + the new families + 10 noise lines); `ParseConfidenceTest` bands and reasons; `NoiseClassifierTest` (promo/OTP line → stored, flagged noise, not an Inbox card, not in ledger or CSV transaction rows); `UserTemplateMatcherTest` (slot extraction, sender scoping); Room migration test for `user_alert_templates`; androidTest for the teach flow.

### UI
- Teach the parser: [2137:2311](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2311). Confidence chip + "why" line on the Inbox card: [2137:2287](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2287).

## C. Own-account and card resolution by last 4 / masks (P-A*)

### Requirements
- An alert lands on my account whatever mask it uses (`XX468`, `XXXX2468`, `ending 2468`, `••2468`, `Card 2468`), across SMS, email and issuer apps.
- A co-branded card (issuer app vs partner bank) is one account.
- When digits are ambiguous, Inbox asks me once and remembers.
- Money between my own accounts is a transfer, not income or spend.
- A vague "card" alert (`Card 1357`, `card ending 1357`) gets **no default account type and no fallback account** (decision 3). It is matched by last 4 against saved account identifiers: real cards/accounts, user-created custom cards, and aliases. Exactly one match → assigned to that account with that account's type. No match or 2+ matches → unassigned, and Inbox shows the "which account?" prompt (Figma P2).
- Account and merchant pickers list options from the DB, ordered by usage frequency, ties broken by most recent use, with type-to-filter (decision 4, section F).

### Findings
- Same account seen as a 3-digit SMS mask (9 rows) and a 4-digit email mask (9 unique) → S4's suffix rule covers it only while one candidate exists.
- 5 alerts name a **second** own account (`& Acct XX468 credited`); 6 IMPS credits on the receiving side are typed CREDIT; 0 transfers linked.
- One card appeared under two issuers (18 rows, now cleaned up by hand); 7 rows still carry the wrong source bank.
- 23 of 71 transactions have no account (mostly digitless chat cashback and issuer repayments).

### Design and plan
- P-A1 ships Room v23. `LAST4` and `MASK3` are derived from `accounts.lastDigits`; the table stores only extra identities such as `ISSUER_ALIAS`, and a merged tombstone backfills the alias `BANK:digits`.
- **`account_identifiers`** table (Room v23): `(id, accountId FK, idType ISSUER_ALIAS|SENDER|VPA|IFSC, value, source PARSER|USER|MERGE, createdAt, updatedAt, deletedAt)`, unique `(idType, value, accountId)`. No `LAST4`/`MASK3` rows are stored because they equal `accounts.lastDigits`; merges (S4) add `ISSUER_ALIAS` (`SLICE:1357` → the card).
- `AccountMatcher` order: exact identifier → issuer alias → 4-digit suffix → 3-digit suffix (unique) → single account for bank+kind → **ambiguous** (≥2) → ask. Never create a new account when an identifier match exists under another bank code.
- **Vague `CARD` instrument (decision 3):** no default type, no fallback account. Look up the last 4 (suffix match for 3-digit masks) in `account_identifiers` across **all** saved accounts regardless of bank code or kind, including custom cards and `ISSUER_ALIAS`/user aliases. Exactly one account → use it (its stored kind stays). Zero or 2+ → leave the transaction unassigned (`accountId = null`, no account created) and mark it for the "which account?" prompt. The single-account-for-bank+kind step and any auto-create-as-`BANK` path are skipped for vague card alerts.
- **Existing test to change (P-A1):** `AccountMatcherTest.resolveOrCreateNeverTurnsBankIntoCreditCard` (and any sibling) pins a vague `CARD` alert with no existing account to a new account of kind `BANK`. Under decision 3 it must instead assert: no account created, transaction unassigned, prompt flagged. The reuse tests (`…ReusesAcrossProvidersWhenKindDriftsToBank`, `…ReusesDebitAcrossProvidersWhenKindDriftsToBank`) still hold, since the digits match exactly one saved account. Accounts already auto-created as `BANK` from vague card alerts are not rewritten by this slice.
- **Ambiguity prompt** ("Which account is this?", Figma P2, slice P-A2): candidate stays in Inbox with `accountChoiceIds`; choosing one optionally saves a `MASK3`/`SENDER`-scoped identifier. The same prompt covers vague card alerts that matched no saved identifier (decision 3). Options come from the DB-backed, frequency-ordered account picker (section F). The account type picker added in #50 (bank / debit card / credit card when approving a vague card account) is **part of this prompt**: when the user picks an existing account its type is used; when they create a new account from the prompt they choose its type there, so no type is ever guessed.
- **Own transfers**: (1) a second account mask in the same alert, (2) same UTR/IMPS ref on a debit and a credit across own accounts (S4 rule), (3) counterparty = an `OWN_ACCOUNT` counterparty (P-C2) or own-name alias → propose `TRANSFER` with `transferCounterpartyAccountId`; user confirms in Inbox.
- Web: accounts payload gains `identifiers[]` (read-only).

### Tests
- `AccountMatcherTest`: 3↔4 digit, two accounts sharing 3 digits → ambiguous, issuer alias, identifier beats bank code; vague `CARD` + last 4 matching exactly one saved/custom card or alias → that account; vague `CARD` + no match → unassigned, no account created, no `BANK` default; vague `CARD` + two matches (e.g. a debit and a credit card ending 1357) → unassigned + prompt. Repository test: "& Acct XX468 credited" → TRANSFER proposal. Migration v21→v22 test with backfill. Emulator: post a synthetic 3-digit SMS + 4-digit email for one account → one account, one transfer pair.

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

### Design and plan (Room v22 P-C1, Room v23 P-A1)
- **P-C1 capture metadata** (was S8 part 1): `captured_alerts` + `channelKind`, `senderId`, `subText`, `isGroupSummary`, `matchedPatternId`, `parseReasons`; `transaction_facts` 1:1 (`merchantRaw`, `payerName`, `payeeVpa`, `payeeAccountMask`, `payeeIfsc`, `payerVpa`, `payerAccountMask`, `referenceKind`, `utr`, `rrn`, `orderId`, `gatewayDescriptor`, `fieldSourceJson`). Backfill from `captured_alerts.normalizedText` (extractor only).
- **P-C2 counterparties**: `counterparties(id, kind PERSON|MERCHANT|OWN_ACCOUNT|ISSUER|BILLER|WALLET, displayName, defaultCategoryId, ownAccountId, timestamps, deletedAt)`, `counterparty_identifiers(id, counterpartyId, idType VPA|PHONE|ACCOUNT_MASK_IFSC|GATEWAY|NAME_ALIAS|MID, normalizedValue, source PARSER|USER|STATEMENT, confidence, lastSeenAt)` unique `(idType, normalizedValue)`; `transactions.counterpartyId` (SET_NULL). Seed OWN_ACCOUNT rows from accounts.
- **P-C2b shipped (Room v24)**: transaction_facts written + backfilled, OWN_ACCOUNT seeded, merge/split/forget with undo, counterparty merchant rules, apply-to-similar toast. P-A4, P-P1, P-A2, P-A3 shipped in the same PR (proposal only for DEBIT; pickers by frequency).
- **P-C2 shipped core**: VPA and NAME_ALIAS resolution, capture autofill of missing merchant/category, and USER learning on approve/edit are implemented; apply-to-similar links reviewed rows and fills only missing categories. P-C2b covers `transaction_facts` backfill, OWN_ACCOUNT seeding, merge/split/forget, counterparty merchant rules, and apply-to-similar UI.
- **Lookup order at capture**: VPA > phone > account mask + IFSC > gateway + cleaned name > name alias. Hit → fill payee/category as AUTOFILL. Miss → create a *pending* counterparty only after the user approves the row.
- **Learning**: user edits payee → add NAME_ALIAS + any identifiers on that row; "Apply to N similar" over past rows. Statement import (P-C4): for a matched line (UTR, else amount + day + account), add STATEMENT-sourced VPA/phone identifiers to the row's counterparty at lower confidence; never auto-merge two counterparties.
- **Merge/split/forget**: merge moves identifiers and `transactions.counterpartyId` with undo; split moves chosen identifiers to a new counterparty; forget soft-deletes identifiers (privacy).
- **Rules**: merchant rules can target a counterparty id, not only a name substring.
- **Sync/web (P-C5)**: `GET /api/v1/counterparties` (+identifiers; the local dashboard shows them in full like the phone, decision 5; any web export asks Masked or Full, section G) and `counterpartyId` on transactions; read-only in v1. Web Counterparties view.
- Privacy (decisions 1 and 5): other people's VPAs, phone numbers and account identifiers are **stored in full** in the on-device DB (`counterparty_identifiers.normalizedValue`, `transaction_facts` VPA/phone/mask fields) and **shown in full in the app**, with no masking or tap-to-reveal. Every export asks **Masked** or **Full** before writing (section G, slice P-X1). Logs, screenshots and repo fixtures stay masked, and the privacy-fixtures rule still applies: never commit real data; use synthetic values such as `1357`, `2468`, `asha.test@okaxis`.

### Tests
- Migration v21→v22 (`MigrationTestHelper`), backfill test; `CounterpartyResolverTest` priority order and "never override USER"; repository tests for learn-on-edit and apply-to-similar; statement-learning test with a synthetic SBI-style narration `UPI/DR/600000001357/TESTMERC/SAMP/asha.test@ok/UPI`; merge/split/forget with undo; Sync GET contract test (`SyncApi`); web `syncClient` types + `CounterpartiesView` component test; emulator: post two synthetic alerts with the same VPA → second fills the name.

### UI
- Counterparty detail: [2137:2241](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2241). Link this UPI ID: [2137:2269](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2269). Web Counterparties: [2137:2343](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2343).

---

## F. DB-backed account and merchant pickers (decision 4, new slice P-P1)

### Requirements
- Every picker where I choose an account or a merchant/payee is filled from the DB, not from free text or a fixed list:
  - **Account**: the Approve dialog, transaction edit screens (Home, card detail), the "Which account is this?" prompt (P2), and statement/repayment account choice.
  - **Merchant / payee / counterparty**: the Approve dialog, edit screens, and counterparty linking ("Link this UPI ID", P4).
- Accounts listed: all saved cards and accounts (imported or auto-created and approved) **plus user-created custom cards**. Archived or deleted accounts are left out.
- Merchants listed: known merchants (past payees, merchant rules) and counterparties (`counterparties.displayName`), deduplicated case-insensitively; display name follows the display Title Case rule (P-N2) when that has shipped.
- Order: **usage frequency** (number of approved, non-deleted transactions using that account or merchant/counterparty), **ties broken by most recent use**, then name. Accounts and merchants never used yet come last, alphabetically.
- **Type-to-filter**: typing narrows the list (case-insensitive substring; accounts also match last 4 or alias). The filtered list keeps the same order. A typed merchant that matches nothing can still be saved as a new name.
- Pickers never change a stored value on their own; they only offer choices.

### Design and plan
- `PickerOptionsRepository` (or DAO queries) returning `PickerOption(id, label, subtitle, usageCount, lastUsedAt)` for accounts and merchants.
- Accounts: `accounts` LEFT JOIN approved transactions, `COUNT` + `MAX(occurredAt)`, include custom cards; aliases from `account_identifiers` (P-A1) shown as subtitle and searchable.
- Merchants: union of distinct transaction payees/counterparties and `counterparties` (P-C2), grouped by case-insensitive cleaned name or `counterpartyId`, with count + last use.
- One shared ordering function `PickerOrdering.byFrequencyThenRecent` used by all pickers; XML Views (`AutoCompleteTextView`/list dialog with a filter), no Compose.

### Tests
- Unit `PickerOrderingTest`: higher count first; equal counts → most recent first; unused → last, alphabetical.
- DAO/repository tests (Room in-memory): account list includes custom cards, excludes archived/deleted and soft-deleted transactions from counts; merchant list merges a payee and a counterparty with the same name ignoring case; type-to-filter keeps order and matches last 4 / alias.
- androidTest: Approve dialog account spinner/list shows the most-used account first; typing `1357` filters to the card ending 1357.
- Emulator: post synthetic alerts, approve with different accounts/merchants, reopen Approve → order follows frequency.
- Privacy: screenshots for reports mask names and digits.

### UI
- "Which account is this?" (P2): [2137:2222](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2222). Inbox card (P5): [2137:2287](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2287). Link this UPI ID (P4): [2137:2269](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2269).
- **Figma (updated 2026-12-12):** P2 and P5 now show the frequency-ordered options loaded from the DB (saved accounts/cards + custom cards; known merchants/counterparties), each with a "used N×" hint and a type-to-filter search field, and show the vague card case where nothing is preselected and the account stays unassigned until the user picks. P2 also shows #50's type choice for a new account. Export choice (P7): [2140:2226](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2140-2226).

---

## G. Export Masked / Full choice (decision 5, new slice P-X1)

### Requirements
- **In the app** (phone screens, counterparty detail, Inbox card, and the web dashboard reading the phone): other people's UPI IDs, phone numbers and account identifiers are shown **in full**. No masking and no tap-to-reveal.
- **Every export asks first.** Before writing a file, the CSV ledger export, the card statements CSV, and any future phone or web dashboard export show a **Masked / Full** choice. The file is written only after the user confirms the choice; Cancel writes nothing.
- **Masked**: third-party identifiers (VPAs, phone numbers, account numbers/masks beyond the last 4) in structured columns, and the `raw_alert_text` (masked raw text), are written in masked form (`asha.***@okaxis`, `******1357`, `XX2468`).
- **Full**: those values are written as stored.
- **Default selection: Masked** (preselected, the safer choice if the file is shared or attached somewhere). The dialog still always appears; the choice is never skipped or remembered as "don't ask again".
- Logs, screenshots and repo fixtures stay masked; the privacy-fixtures rule is unchanged.

### Design and plan
- Replace S7's opt-in checkbox **Show full alert text** (`CsvExportOptions.showFullAlertText`, default off) with a required radio choice **Masked** (default) / **Full** in the existing export dialog (`dialog_export_csv.xml`, XML Views). One `ExportPrivacy.MASKED|FULL` value drives the ledger CSV, the unmatched-alert rows and `card_statements.csv` in the same export.
- Extend masking from `raw_alert_text` to any structured identifier columns added by P-C1/P-C2 (VPA, phone, counterparty account). Reuse `AlertTextMasker` for raw text.
- Web: if a dashboard export is added, it shows the same choice with the same default.
- **S7 / PR #44:** #44 is **merged** on 2026-12-12 (16:00 IST, `9fef532`). It masks `raw_alert_text` by default and offers the optional "Show full alert text" checkbox; it does not ask Masked or Full, and it does not mask structured columns. P-X1 changes this merged behaviour to the required choice. Nothing on the PR needs doing.

### Tests
- `CsvLedgerExporterTest`: Masked output contains no full VPA (e.g. `asha.test@okaxis`) and no full phone number (e.g. `9000001357`), in `raw_alert_text` or structured identifier columns; Full output keeps them exactly as stored.
- Masked card statements CSV masks any identifier it carries; Full keeps it.
- ViewModel/dialog test: export does not start until a choice is confirmed; Masked is preselected; Cancel writes no file; the choice is asked again on the next export.
- Emulator: export twice with synthetic data, once Masked and once Full, and check both files.
- Web (if a dashboard export exists): component test for the same prompt and default.
- Privacy: test fixtures use synthetic identifiers only.

### UI
- Export: Masked or Full (P7): [2140:2226](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2140-2226). Shows the required radio choice with Masked preselected, a one-line explanation of each, Cancel and Export, and no "don't ask again"; applies to the ledger CSV and the card statements CSV. Page: https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2196.

---

## Implementation order

Sizes: **S** ≤1 day Sonnet build · **M** 1–3 days · **L** Opus plan-then-build. Each slice is one branch/PR per [`pending.md`](../planning/pending.md) workflow. The same numbered order is in the P0b section of [`pending.md`](../planning/pending.md).

UI for every slice with screens: [Figma page "Parsing & identity mapping — Dec 2026"](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2196).

| # | Slice | Goal | Size | Depends on |
| --- | --- | --- | --- | --- |
| 1 | **P-R1** | Regression corpus + `ParserCorpusTest` (synthetic) | S | — |
| 2 | **P-E1** | Sender registry (DLT prefix normalise, email sender map, trusted senders) | S | — |
| 3 | **P-R3** | Noise classifier (package denylist, promo veto); **keep** noise, stored and flagged, hidden from Inbox | S | P-R1 |
| 4 | **P-E2** | Bank iMobile IMPS email (`a.m./p.m.`) + bank SMS "credited:Rs" and "debited with … & Acct XX credited" (S5 leftover) | S | P-R1 |
| 5 | **P-E3** | Wallet "payment of ₹ N to X was successful" / "was paid on <shop>" + per-line gate in bundles (non-financial lines kept as noise) | S | P-E1 |
| 6 | **P-N1** | `CounterpartyNameExtractor` + cleanup (payee/payer groups, own-name and issuer rejection) | M | P-R1 |
| 7 | **P-E4** | Email body vs subject, footer stripping, truncation flag | M | P-E1 |
| 8 | **P-C1** | Capture metadata (`captured_alerts` cols incl. noise flag, `transaction_facts` with full identifiers, backfill) — was S8 part 1 | L | P-N1 |
| 9 | **P-A1** | `account_identifiers` + matcher order (Room v23, after P-C1); vague card: exact-one identifier match or unassigned, change the test pinning vague card to `BANK` | L | P-C1 |
| 10 | **P-C2** | Counterparties + identifiers stored in full, autofill at capture, learn on edit, apply to similar — was S8 part 2 | L | P-C1 |
| 11 | **P-A4** | Own-transfer proposals (second mask in alert, shared ref, OWN_ACCOUNT counterparty) | M | P-A1, P-C2 |
| 12 | **P-R2** | Confidence v2 with reasons (stored) | M | P-C1 |
| 13 | **P-U1** | Inbox card: payee, identifier, confidence + why (Figma P5) | M | P-R2, P-C2 |
| 14 | **P-P1** | **New.** DB-backed account and merchant pickers, ordered by usage frequency then most recent use, type-to-filter (section F) | M | P-A1, P-C2 |
| 15 | **P-A2** | "Which account is this?" prompt (Figma P2), incl. unmatched vague card alerts and #50's account type picker; uses the P-P1 account picker | M | P-A1, P-P1 |
| 16 | **P-A3** | Account identifiers screen + issuer alias (Figma P1) | M | P-A1 |
| 17 | **P-C3** | Counterparty detail + "Link this UPI ID" sheet, merge/split/forget (Figma P3, P4); linking uses the P-P1 merchant picker | M | P-C2, P-P1 |
| 18 | **P-N2** | Display Title Case with keep-list (closes P2 item) | S | P-N1 |
| 19 | **P-E5** | Info alerts routing (refund initiated, failed, mandate, SIP, gift card) | M | P-C1 |
| 20 | **P-C4** | Learn identifiers from statement import (UTR / amount+day join) | M | P-C2 |
| 21 | **P-C5** | Sync GET counterparties + web Counterparties view (Figma W1); identifiers shown in full in the dashboard like the phone (decision 5) | M | P-C2 |
| 22 | **P-R4** | Teach the parser (local templates, Figma P6) | L | P-R2 |
| 23 | **P-X1** | **New.** Export asks Masked or Full (default Masked) for the CSV, card statements CSV and any future/web export; replaces S7's "Show full alert text" checkbox; app shows identifiers in full (section G, Figma P7) | S | P-C2 (and S7/#44, merged) |

Order change from the first draft: **P-P1** (DB-backed frequency pickers) is new and sits at 14, after P-A1 and P-C2, because it lists saved accounts/aliases and stored counterparties; P-A2 and P-C3 now depend on it because their prompts and linking sheet use those pickers. Nothing else moved. P-R3 stays at 3 although noise storage gets its own column only in P-C1: until then it can mark noise with the existing unmatched state.

Later change (decision 5): **P-X1** (export Masked/Full choice) is new and appended at 23. It depends only on P-C2, which adds the stored counterparty identifiers the export masks, and on the merged S7 export, so it could also be built any time after P-C2; it is last so the earlier numbering stays the same.

## Decisions (2026-12-12)

Owner decisions. They replace the earlier open questions.

1. **Other people's identifiers are stored in full on the device.** UPI IDs, phone numbers and account identifiers of counterparties are stored in full in the on-device DB. How they are shown and exported is set by decision 5: shown in full in the app; exports ask Masked or Full; logs, screenshots and any repo fixtures stay masked. The privacy-fixtures rule still applies: never commit real data; use synthetic digits such as `1357` or `2468`. Affects: E (privacy line), P-C1, P-C2, P-C5, P-X1.
2. **Noise alerts are kept, not dropped.** Promos, OTPs and similar alerts are stored and flagged as noise, hidden from Inbox by default, and kept for future analysis. Affects: A (bundle lines), B (noise classifier), P-R3, P-E3, P-C1.
3. **Vague "card" alerts: no default account type and no fallback account.** First match the last 4 against saved account identifiers: real cards and accounts, plus user-created custom cards and aliases. Exactly one match → assign that account. Otherwise leave the transaction unassigned and show the "which account?" prompt in Inbox (Figma P2). The existing test pinning a vague card to `BANK` (`AccountMatcherTest.resolveOrCreateNeverTurnsBankIntoCreditCard`) must change in P-A1. #50's account type picker is part of the prompt. Affects: C, P-A1, P-A2.
4. **Account and merchant pickers are filled from the DB.** Used by the Approve dialog, edit screens, "which account?" and counterparty linking. Accounts: saved cards and accounts plus custom cards. Merchants and payees: known merchants and counterparties. Both ordered by usage frequency, ties broken by most recent use, with type-to-filter search. New slice P-P1 (section F). Figma frames P2 and P5 show the frequency-ordered DB options (updated 2026-12-12).
5. **Display in full; exports ask Masked or Full.** In the app, other people's UPI IDs, phone numbers and account identifiers are shown in full, with no masking or tap-to-reveal. Every export (CSV export, card statements CSV, any future or web dashboard export) asks the user to choose **Masked** or **Full** before writing the file. Masked replaces third-party identifiers (VPAs, phones, account numbers) and the masked raw text with masked forms; Full includes them as stored. Default selection: **Masked** (safer if the file is shared), but the dialog always asks. Logs, screenshots and repo fixtures stay masked; the privacy-fixtures rule is unchanged. Owned by new slice P-X1 (section G). S7 (#44, merged 2026-12-12) masks raw text by default behind an optional "Show full alert text" checkbox and must be changed to this required choice. Figma: P7 "Export: Masked or Full" [2140:2226](https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2140-2226).
