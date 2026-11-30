# Parser accuracy plan (from CSV exports, 2026-11-28)

Status: first-fix plan · group E (dedupe) shipped; group A + H3 (parser hygiene, Gmail bundle split) shipped except Title-Case merchants; the rest not shipped  
Audience: implementers  
Related: notification parser, statements, repayments, accounts, export, metadata

This is the plan to pick up first. Work the groups in the "Updated fix order" section (Addendum 2). Start with dedupe (group E), then parser cleanup (A+H3) and statement/repayment formats (H1). Cursor model and mode are listed per group, and ready-to-paste prompts are in the report and in Addendum 2.

Evidence is from two user CSV exports plus `origin/main` at `380af47`, not an on-device check. Account numbers are masked to the last 4 digits. This document does not change runtime behavior.

---

# ftracker parser accuracy, from Harsh's two CSV exports (2026-11-28)

Repo state read: `origin/main` @ `380af47` (read-only worktree, nothing modified or pushed). Exports: older ~Nov 6 (103 rows) and newer ~Nov 27 (233 rows = 84 transactions + 149 unmatched alerts). Older is an exact subset of newer; no row was edited between the two.

Evidence tags used below: **[D]** = seen directly in the CSV, **[C]** = from reading the code (file:line on `origin/main`), **[I]** = inferred (stated with why). I did not run the app or emulator. To check failures I ported the 31 regexes to Python and ran all 149 unmatched alert texts through them: all 149 still fail on `main` (so the failures are real), and I tested the fixes' target texts with synthetic fixtures.

> **Update 2026-11-29:** see "Addendum 2" at the end for repayments, billing cycles, card/merchant attribution (44 of 84 rows wrong), and a metadata/counterparty storage proposal. The earlier sections are unchanged.

## Verdict

Yes, the parser is wrong in several ways. Mostly it is fixable with small pattern changes. The most damaging problems are not the missing patterns but four structural ones:

1. **One whole bank account is invisible.** ICICI savings (••0415) is never parsed. Its 4 salary/NEFT credits (₹126,130) and 5 IMPS debits to your SBI account (₹126,200) are unmatched. So SBI shows ₹126,200 of "income" that is really your own transfers. In the ledger, ₹164,194 of the ₹177,352 total credits (93%) is own-money movement (IMPS from ICICI, Groww, card repayments), not income. [D]
2. **Duplicates are ingested twice and nothing catches them.** Gmail re-posts every email as a second notification, so 11 Gmail pairs (₹3,501 of spend double-counted) sit in the ledger. All unmatched alerts are 38% duplicates (57 of 149). [D]
3. **`axis-upi-debit` is a catch-all that mangles 25 rows.** It labels non-Axis emails as AXIS/UPI, and captures garbage merchants like "e 19-Nov-26 To …" (20 rows, ₹31,940). [D][C]
4. **22 transactions have no account, and your Slice card exists as two accounts** (SLICE ••7878 and AXIS ••7878). [D]

Also: the dedupe code works on paper, but the export can't show it (see section 4), so "empty `possible_duplicate_of_id`" is **not** evidence that dedupe is broken.

## Ranked corrections

| # | Correction | Rows affected | ₹ affected | Effort |
|---|---|---|---|---|
| 1 | Parse ICICI savings (SMS + iMobile email) and link IMPS as a transfer to SBI | 19 unmatched alerts (9 real events) + 5 SBI credits mis-typed as income | ₹126,130 credits missed, ₹126,200 debits missed / mislabeled | Sonnet (patterns) + Opus (linking) |
| 2 | Dedupe: Gmail/WhatsApp double-post, no-account rows never deduped, fingerprint | 19 extra tx rows, 57 extra unmatched rows | ₹3,501 debits + ≥₹1,000 credits double-counted | Opus |
| 3 | Fix `axis-upi-debit` (substring `at`, forced AXIS/UPI, no reference) | 25 tx rows (20 garbage merchant) | ₹31,940 garbage-merchant; bank/channel wrong on ₹35,113 | Sonnet |
| 4 | Account assignment (no digits, 3-vs-4 digit mismatch, duplicate 7878 account) | 22 tx without account + 18 on AXIS ••7878 | ₹31,799 debits + ₹14,734 credits without account | Opus |
| 5 | Missed real events in bundled/unsupported formats (Slice/Amazon Pay bundles, PayZapp, Navi, SBI NEFT email) | 9 events | ₹17,013 + ₹183 + ₹1,009 | Sonnet |
| 6 | Unsupported formats whose twin is already captured (HDFC SMS, HDFC `*` merchants, Slice repayment email, HDFC card-credit SMS, Amazon Pay) | 22 unmatched rows | ₹6,890 + 12,834 + 8,642 + 799 (already in ledger) | Sonnet, **only after #2** |
| 7 | Date-only `occurred_at` (midnight IST, `18:30Z`) | 27 tx rows | ₹198,661 | Sonnet |
| 8 | Stop storing noise and sort money-related non-transactions | 52 noise + 47 info alerts (66% of unmatched) | n/a | Sonnet |
| 9 | WhatsApp cashback rows auto-approved with no account | 14 tx rows | ₹1,900 credits | Sonnet |
| 10 | Export gaps | all | n/a | Sonnet |

## 1. Merchant / name quality (84 transactions)

By count: 25 empty, 20 garbage, 1 wrong field, 5+ truncated, plus inconsistent spellings. No raw VPAs or bank boilerplate appeared in merchant names other than the garbage rows. [D]

| Row (tx#, date) | Stored `merchant_or_title` | Expected | Root cause |
|---|---|---|---|
| 49–60, 71–76 (18 rows, Nov 19–24, ₹15–₹200) | `e 19-Nov-26 To METROPOLITAN TRANSPORT CORPORATION CHENNAI LIMITED RRN …6786 Best` (also `… To Madurai express RRN …`, `… To Vendoliteindia 09 RRN …`) | Metropolitan Transport Corporation Chennai / Madurai Express / Vendoliteindia / Madras Craft Foundation | `axis-upi-debit` `IndianBankTransactionPatterns.kt:151`: `(?:upi\s+to\|\bto\b\|at)` has **no word boundary on `at`**, so it matches the "at" in "D**at**e", and the lazy merchant then swallows the date, "To", name and the RRN up to "Best". `docs/supported_transaction_patterns.md:285` admits this. I reproduced it exactly in a synthetic fixture. [D][C] |
| 17 (Oct 31, ₹20,000) | `ed queries please reach out to AXIS MUTUAL FUND Please report this payment if you find it …` | Axis Mutual Fund | Same rule: "at" inside "rel**at**ed queries". Reproduced. |
| 61 (Nov 21, ₹11,000) | `use the club facility` | cannot tell without raw text [I] (almost certainly the same "at"/"to" capture) | Same rule |
| 64, 65 (Nov 22, ₹3,018, two copies) | `SmartEMI` | Flipkart (via PayU). HDFC SMS twin in unmatched says `PYU*Flipkart` | Wrong field captured: "SmartEMI" is the EMI-conversion boilerplate in the HDFC email, not the payee. [D] cause [I] |
| 14 (Oct 29, ₹16,236.55) | `GROWW INVE` | Groww Invest Tech | SBI IMPS SMS truncates the sender name to 10 chars; the NEFT email (unmatched) has the full name. [D][I] |
| 15, 16, 41, 47, 83 (₹10,000–46,800) | `VISHAL KUM` (own name, truncated) | not a merchant: own transfer from ICICI ••0415 | IMPS SMS payload; no own-account detection (see section 5). [D] |
| 23 / 78 / HDFC SMS twin | `HEADPHONE ZONE PRIVATE LIMITED` vs `Headphone zone` vs SMS `RSP*HEADPHONE ZONE PRI` | one canonical "Headphone Zone" | No alias or gateway-prefix cleanup. `cleanMerchantName` `RegexTransactionParser.kt:294-300` only trims punctuation. Also inconsistent: `Dmart`, `Ajio`, `Instamart` vs `Swiggy Instamart`. [D][C] |
| 1, 10, 37, 43 | `Ms navin bhandar`, `New mezban biryani palace`, `Fresh chicken new`, `Madurai express` | Title Case: "M/s Navin Bhandar" etc. | Slice SMS gives payee text as typed; nothing normalizes casing. [D] |
| 8 | `Asish nag` | a person | No person-vs-merchant signal in the schema. Also 35, 36, 38, 39 (SBI UPI credits from people, upper-case). [D] |
| 22, 23 | `Little Astronaut`, `HEADPHONE ZONE PRIVATE LIMITED` (bank AXIS, channel UPI, but instrument CARD ••1994) | OK names, but wrong bank/channel | Merchant is fine; the fault is `axis-upi-debit` forcing AXIS+UPI on a card payment (section 3). [D] |

**25 empty merchants, by cause:**
- 14 WhatsApp rows (tx 3–7, 66–70, 79–82). Cashback-style pattern, no merchant. [D]
- 5 Slice repayment SMS (27–30, 42) and 3 HDFC card-credit SMS (2, 48, 77). The repayment patterns have no merchant group (`IndianBankTransactionPatterns.kt:242-267`), expected value is "Card repayment (own)". [C]
- 2 SBI BHIM credits ₹30/₹5 (33, 34) and 1 Slice savings debit ₹13,428 (12). Tx 12 is the debit for the Jio Platforms IPO mandate ("₹13,428" request in unmatched #5, Oct 23); the mandate alert names the payee but is unmatched, so the merchant is lost. [D]

**Root causes ranked:** (1) `axis-upi-debit` `at`; (2) merchant char class `[a-zA-Z0-9 ._&/@\-]` (`IndianBankTransactionPatterns.kt:10`) lacks `*`, which breaks every gateway name (`RAZ*`, `RSP*`, `PYU*`) so the HDFC email never matches (section 2); (3) no merchant normalization; (4) no counterparty kind.

## 2. Missed notifications (149 unmatched alerts)

Storage path: `FtrackerNotificationListener.kt:25-47` stores any notification that passes `hasTransactionSignal`; there is **no package allowlist and no group-summary check**. [C]

**Counts [D]: (a) real transaction 50, (b) money-related non-transaction 47, (c) noise 52.** (Class (a) splits into 28 rows where the money is genuinely not in the ledger and 22 rows whose event is already captured from another source.)

### (a) Real transactions missed (50 rows)

| Group (sender/format) | Rows | Distinct events | ₹ | Why it fails | Code |
|---|---|---|---|---|---|
| ICICI savings SMS credit `…Account XX415 credited:Rs. 46,271.00 on …. Info INF*INFT*…*SAL…` (4 alerts: 2 salary-like, 2 NEFT-IN) | 4 | 4 | ₹126,130.13 | Verb-first, `credited:Rs.` has no space/amount-first form. Every pattern is amount-then-verb. | no pattern; patterns file `:12-449` |
| ICICI savings SMS IMPS debit `…Acct XX415 debited with Rs 17,000.00 on 12-Nov-26 & Acct XX684 credited.IMPS:…` | 5 | 5 | ₹126,200 (own transfer to SBI ••2684) | `debited with Rs N` is verb-first. The SMS even names the destination account (XX684). | none |
| ICICI iMobile email `online IMPS payment of Rs. 17,000.00 towards <own name> on Nov 12, 2026 at 04:44 p.m. from your ICICI Bank Savings Account XXXX0415` | 10 (each event posted twice by Gmail) | same 5 | same ₹126,200 | "payment of Rs N towards NAME" form; `p.m.` time not supported. | none; `OCCURRED_ON_DATE` `RegexTransactionParser.kt:448-451` |
| SBI NEFT credit **email** (`neftinfo`: `Credited to Your A/c: XX2684 Amount: INR 15,360.50 UTR No.… Sent by: …`) | 3 | 2 missed (Oct 27: ₹15,360.50 Groww, ₹1,357.39 NSE clearing); the third (₹10,000, Nov 1) is already in the ledger as tx 21 | ₹16,717.89 | Existing `sbi-neft-credit` (`:420-434`) is the SMS shape `…credited to your a/c … neft … utr REF by NAME`. The email is `Amount: INR N`, labeled fields. | `:420-434` |
| Gmail bundled "N new messages" with Slice subject lines `slice ₹60 spent on your credit card` | 3 notifications (5 lines) | 4–5 (₹60 appears in two bundles, may be one event) | ₹123–183 | Summary notification: only subject lines, no card digits/merchant; no pattern; bundle not split. | listener `:49-77` joins lines; no `FLAG_GROUP_SUMMARY` handling |
| Gmail bundled Amazon Pay `Rs 534.00 was paid on Amazon.in` / `Rs 475.00 was paid …` | 2 | 2 | ₹1,009 | Same bundle problem plus no "was paid on Amazon.in" pattern. | same |
| PayZapp `Payment sent successfully Your payment of Rs.282 to PZ HDFC CC BILLPAY UPI was successful` (package `com.hdfcbank.payzapp`) | 1 | 1 (the debit side of the ₹282 HDFC card credit, tx 2) | ₹282 | Package is handled (stored), but "payment of Rs N to X" has no pattern. | none |
| Navi `Received ₹13 from NAVI LIMITED Deposited in your State Bank of India account.` | 1 | 1 | ₹13 | `generic-received-in-account` (`:311-324`) requires "in your … account(digits)"; here no digits and "Deposited in your" follows. | `:311-324` |
| **Subtotal: events with no ledger entry** | **28 rows** | **19–20** | **₹270,535** (₹144,335 excluding the own IMPS transfers) | | |

Already in the ledger from another source, but this alert's format fails (22 rows). Fixing these *creates duplicates* unless section 4 lands first:

| Group | Rows | ₹ | Why it fails |
|---|---|---|---|
| HDFC card SMS `Spent Rs.497.88 On HDFC Bank Card 1994 At UBER INDIA SYSTEMS On 2026-10-31:08:19:32.` (every card spend has this SMS) | 7 | ₹6,890.40 | Verb-first `Spent Rs.N On HDFC Bank Card …`. The date form `2026-10-31:08:19:32` (ISO date + colon + time) isn't recognized by `OCCURRED_ON_DATE`. Twin tx 18, 26, 22, 23, 32, 63, 64/65. |
| HDFC InstaAlerts email `…debited from your HDFC Bank Credit Card ending 1994 towards RAZ*little astronaut on …` | 2 | ₹2,348 | The rule exists (`hdfc-credit-card-debit` `:28-41`), but the merchant char class has no `*`, so "RAZ*little astronaut" cannot match and the regex slides to a later "at". Reproduced: `UBER INDIA SYSTEMS` variant matches, `RAZ*` variant doesn't. |
| Slice repayment email `We've received your repayment of ₹2,730 for the slice credit card` | 7 | ₹12,834 (5 events; one ₹5,616.95 posted 3 times) | `slice-credit-card-repayment` `:242-253` only matches SMS wording `repayment of Rs N received for the slice credit card`. SMS twins are tx 27–30, 42. |
| HDFC SMS `Online Payment of Rs.8642 vide Ref# … was credited to your card ending 1994` | 1 | ₹8,642 | `credit-card-payment-received` `:254-267` wants "payment of … received towards … available limit is". Twin tx 77. |
| Amazon Pay `Your payment of ₹ 799.0 to Grey Soul Coffee Private Limited was successful` | 4 | ₹799 | No pattern. Twin tx 46. |
| SBI NEFT email ₹10,000 (see above) | 1 | ₹10,000 | Same as the NEFT email. Twin tx 21. |

### (b) Money-related non-transactions (47 rows)

| Kind | Rows | Note |
|---|---|---|
| Card statements/bills (CRED "New smart statement … Bill amount ₹8,642 Due date December 13, 2026", BHIM "bill … of ₹5616.95 is now generated … 2026-11-28") | 14 | These carry bill amount + due date, exactly what `parseStatement` (`RegexTransactionParser.kt:45-69`) wants, but patterns need "total due / pay by" and the due-date formatter list (`:73-90`) has no full month name ("December") or ISO date. |
| Slice own-account transfers ("transferred ₹11,000 from Emergency fund to slice xx7425 savings") | 6 (2 events, ₹19,000) | Own transfer; should be a TRANSFER or be ignored. |
| Bill reminders (Jio postpaid ₹706.82 due Nov 30; Amazon Pay) | 5 | Obligation, not a transaction. |
| Refund initiated (Razorpay ₹999, Headphone Zone) | 3 (one event) | Credit expected in 5–7 days; the credit alert itself isn't captured. |
| bigbasket "₹100/- credited to your bigbasket account" | 3 | Wallet credit. |
| CRED bill-payment confirmation (₹5,616.95 Slice, ₹8,642 HDFC) | 3 | Twins in ledger. |
| Ride receipt (Uber ₹1,103.78) | 2 | Twin tx 19. |
| UPI-IPO mandates (Jio Platforms ₹13,428, another ₹15,000) | 2 | Pending approvals; the debit later arrives as tx 12 with no merchant. |
| EMI-conversion offers | 2 | Promo. |
| Gift card received ₹3,500 | 2 | Wallet credit. |
| Payment-failed notices (Razorpay ₹3,198, Headphone Zone) | 2 | The payment later succeeded (tx 78); useful to suppress. |
| Order cancelled, Groww SIP cancelled, Groww withdrawal notice | 1 each | Info. |

### (c) Noise (52 rows)

AJIO shipping (14), JioMart promos/WhatsApp (26), SBI rewards e-statements (3), Grok Bot/Wardrobe app (3), bank promo (2), merchant order confirmations (4).

**Why noise passes the filter:** `hasTransactionSignal` (`RegexTransactionParser.kt:204-223`) uses plain `contains` for verbs (`:372-393`), so **"paid" matches "Pre*paid*"** (AJIO "Mode of Payment Prepaid", Wardrobe "prepaid orders"), "cashback" matches JioMart wallet text, "received" matches order confirmations. [D][C]

**Recommendation:** (c) should not be stored at all (listener allowlist plus word-boundary verbs). 52 rows (35%) of unmatched plus a WhatsApp group-chat message that got appended to a CRED alert (privacy: personal chat text is being stored and exported). (b) should be stored but routed: statements → `card_statements`, reminders/mandates/refunds → a separate "info" state that is not an unmatched Inbox card.

**Duplicate unmatched alerts:** 92 unique texts across 149 rows; 33 groups repeat; 57 extra rows (38%). Gmail re-posts under a different notification key (`…|0|gig:…` and `…|<hash>|gig:…`), WhatsApp posts the same text under two forms (`CRED …` and `WhatsApp CRED: …`). The fingerprint includes the notification key (`RoomTransactionInboxRepository.kt:915-926`), so each re-post is a new alert. [D][C]

## 3. Mis-parsed fields

| Issue | Rows | Evidence and cause |
|---|---|---|
| Bank code AXIS on non-Axis text | 25 (all Gmail) | Every AXIS row came through `axis-upi-debit`, which hard-codes `bankCode="AXIS"` and `channel=UPI` (`:147-158`) and is a catch-all for "amount debited … to/at X". Rows include HDFC card payments (22, 23: AXIS + UPI but instrument CARD ••1994 and account HDFC ••1994), Amazon Pay (46), Slice-card UPI payments (44, 45 sit on the SLICE ••7878 account), fund payments (17, 61). [D] cause [C]; "these aren't real Axis alerts" is [I] (I saw no Axis wording in the unmatched set). |
| Channel UNKNOWN | 11: tx 12 (Slice savings debit), 20 (manual), 66–70, 79–82 (WhatsApp) | `generic-*` patterns carry `UNKNOWN` unless a keyword matches (`resolveChannel` `:233-240`). Repayment credits are labelled CARD only because the word "card" appears. |
| Instrument UNKNOWN | 12: 17, 46, 61, 66–70, 79–82 | No digits; `resolveInstrumentType` `:242-256` falls through. |
| Missing bank code | 9: 66–70, 79–82 | `generic-cashback` (`:298-309`) has no bank and `detectBankCode` (`:258-264`) finds none. |
| Bank detection by substring | latent | `detectBankCode` upper-cases all text and checks `contains("YES"/"BOB"/"SBI"/"PNB"…)`. A word like "yes", or "SBI colony" in a WhatsApp message, assigns a bank. First hit wins in list order. [C] |
| Wrong instrument for repayment credits | 27–30, 42 (CARD/CREDIT_CARD) | Fine for the account, but channel should not be CARD. Minor. |
| Wrong type | none confirmed | DEBIT/CREDIT are correct in all 84, except that **5 IMPS credits and the Groww credit are CREDIT but are transfers** (section 5). |
| `occurred_at` date-only | 27 rows, ₹198,661 | `occurred_at_utc` ends `…T18:30:00Z` = midnight IST (e.g. tx 1 `2026-10-22T18:30:00Z`). `parseOccurredAt` (`:141-159`) falls back to `atStartOfDay(ist)` when the text has a date but no time. In all 26 non-test rows the notification was posted on the same IST day (created-at lag is 0.5–22.8 h) [D], so `postedAtEpochMs` would give the real time. Date-only rows can also only dedupe by "same day" (`PossibleDuplicateMatcher.kt:47-49`). |
| Time-of-day lost for other formats | HDFC SMS `On 2026-10-31:08:19:32` (unmatched), ICICI `04:44 p.m.` | `OCCURRED_ON_DATE` regex `:448-451` only knows `dd-MMM[-yy]`, `d/M/y`, `MMM d, y` plus `at HH:mm`; no ISO date, no `p.m.`. |
| Low confidence | 17 rows ≤0.70 | 14 at 0.67 (= 0.55 base + 0.12 `generic-cashback`, no bank/merchant/digits: a clean fingerprint of the WhatsApp rows), 0.65 (tx 12), 0.70 ×2 (BHIM ₹30, ₹5). |
| Wrong bank on shared digits | tx 22, 23, 44, 45 | Parsed bank is AXIS but the account the row is attached to is HDFC/SLICE. `AccountMatcher.findMatch` (`AccountMatcher.kt:100-104`) requires `bankCode` equality, so auto-resolve would have made "AXIS ••1994". The rows sit on HDFC/SLICE accounts, so someone (you, via edit/merge) fixed the account but left `source_bank_code=AXIS`. The data can't show who. [I] |

**WhatsApp cashback rows (tx 3–7, 66–70, 79–82; 14 rows, ₹1,900): [I] with strong signal.** Confidence 0.67 equals the `generic-cashback` score exactly; no digits/merchant; ICICI-coded rows come from `detectBankCode` finding "ICICI" in text. They were auto-approved with no review (`MoneyInSignals.shouldAutoApprove` `MoneyInSignals.kt:59-61` + `RoomTransactionInboxRepository.kt:275-277`), and with no account they're never deduped. The ₹100 rows line up with Amazon Pay payments minutes earlier (Rs 534 at 15:22 on Nov 22; Rs 475 + "cashback of ₹100.00 is here" at 23:38 on Nov 25), so these may be real Amazon Pay cashback, repeated 4–5× per event; the ₹200 ICICI rows look like card promos [I]. Raw text is not in the export for transactions, so I can't settle this: please open those rows in the app.

## 4. Duplicates

Clusters found (amount + type, within 10 min, or same day if one row is date-only) [D]: **15 clusters, 19 extra rows.**

| Cluster | Rows | Sources | ₹ double-counted |
|---|---|---|---|
| Gmail double-post, Axis-labeled (same ms) | 49/50, 51/52, 53/54, 55/56, 57/58, 59/60, 71/72, 73/74, 75/76 (9 pairs) | `gm`, keys `…|0|gig:…` vs `…|<hash>|gig:…` | ₹470 (₹30, 20, 40, 15, 200, 60, 60, 30, 15 = 470) |
| Gmail double-post, SLICE ••7878 | 44/45 (₹13) | same | ₹13 |
| Gmail double-post, HDFC ••1994 | 64/65 (₹3,018, "SmartEMI") | same | ₹3,018 |
| WhatsApp ICICI-coded credits | 3/4 (same ms), 6/7 (₹200) | `whatsapp`, keys `…=` and `null` | ₹400 (₹200 ×2) |
| WhatsApp ₹100 credits | 66–70 (five rows in 10 min), 79–82 (four rows) | `whatsapp` | up to ₹700 (if each day = one cashback) |
| **Total** | **19 extra rows** | | **₹3,501 debit + ≥₹1,000 credit** |

**Is dedupe broken or never triggered?** Neither claim can be proven from this export. What the code does [C]:
- Dedupe is wired: `findPossibleDuplicateId` (`RoomTransactionInboxRepository.kt:819-869`) at capture sets `possibleDuplicateOfId` on the second copy and blocks auto-approve (`:275`).
- **The export cannot show it.** `approve()` and `editAndApprove()` set `possibleDuplicateOfId = NULL` (`TransactionInboxDao.kt:130-140`, `:142-174`); the export query only selects `isReviewed = 1` (`:306-311`). Every exported row is reviewed, so the column is empty by construction. I can't tell whether the app flagged the 10 account-bearing Gmail pairs and you filed both ("File anyway"), or never flagged them. Check the Inbox for "Possible duplicate" chips on those rows. The earlier PR #12 flow doesn't change this.
- **It structurally can't fire for 22 rows.** `PossibleDuplicateMatcher.findMatchId` returns null when `accountId == null` (`PossibleDuplicateMatcher.kt:29-31`), so all 14 WhatsApp rows and the 5 Slice repayment SMS rows never dedupe. [C]
- **Reference match is unused where it would help.** `findPossibleDuplicateId` `:831-846` needs a `reference` ≥6 chars. `axis-upi-debit` has no `referenceGroup` (`IndianBankTransactionPatterns.kt:147-158`), so the 18 Axis-coded rows have an RRN in the text but empty `reference`. [D][C]
- **Merchant similarity is naive.** `isSimilarMerchant` (`PossibleDuplicateMatcher.kt:54-68`) strips non-alphanumerics and does substring contains; `RSP*HEADPHONE ZONE PRI` vs `HEADPHONE ZONE PRIVATE LIMITED` fails. This will matter the moment HDFC SMS parses (twin of the email).
- **Unmatched alerts are stored twice** by design: fingerprint = hash(package, key, title, text) (`:915-926`). Gmail's changing key defeats it. [D][C]

## 5. Accounts

**22 transactions with no account** (₹31,799 debits + ₹14,734 credits) [D], by cause [D][C]:
- 14 WhatsApp rows: no digits (`persistParsedResult` resolves an account only when `instrument.lastDigits != null`, `RoomTransactionInboxRepository.kt:228-235`).
- 5 Slice repayment SMS (27–30, 42): `slice-credit-card-repayment` has no instrument group (`:242-253`), and the SMS has no digits. The user has exactly one Slice credit card (••7878), so the match is unambiguous; `AccountMatcher.resolveOrCreate` just requires digits (`AccountMatcher.kt:44`).
- 3 Axis-labeled Gmail rows (17, 46, 61): no digits in text.

**Other account problems:**
- **Slice card split across two accounts [I, strong]:** SLICE ••7878 (17 rows, ₹14,550) and AXIS ••7878 (18 rows, ₹940; every one an Axis-labeled Gmail UPI micro-payment). Same last four, both credit-card kind; tx 44/45 (same email shape) were filed under SLICE. One card, two accounts.
- **Missing account entirely:** ICICI savings ••0415 (SMS says `XX415`, email says `XXXX0415`). Nothing from ICICI is parsed (section 2), so the account doesn't exist.
- **3-vs-4-digit mismatch:** `instrumentSignal`/`takeLast(4)` keep what the text gives (`XX415` → `415`, `XXXX0415` → `0415`). `AccountMatcher.findMatch` compares with `==` (`:100-104`), so once ICICI parses, the SMS and email will create two accounts. The counterparty `XX684` (SBI ••2684) has the same problem.
- **Bank/account disagreement:** tx 22, 23 (AXIS bank, HDFC account), 44, 45 (AXIS bank, SLICE account). See section 3.

**Own-account transfers not linked** [D][C]:
- `transfer_counterparty_account_id` is empty on all 84 rows because the capture path always writes `transferCounterpartyAccountId = null` (`RoomTransactionInboxRepository.kt:270`); no pattern emits `TRANSFER` (all 31 patterns are DEBIT/CREDIT, `:12-449`).
- 5 IMPS credits into SBI ••2684 (₹126,200: ICICI → SBI) are typed CREDIT. The matching ICICI debit alerts exist (unmatched) and carry the *same IMPS reference*: ICICI `…IMPS:6302…2681` ↔ SBI tx ref `…2681`; same for 0704, 6717, 9084, 3031. A reference join would link all five.
- Groww withdrawal → SBI (tx 14 ₹16,236.55; Oct 27 ₹15,360.50 notice is in unmatched).
- Credit-card repayments: HDFC 282 (tx 2) and 8,642 (tx 77), Slice 2,730 / 1,881 / 1,584 / 1,022 / 5,616.95 (27–30, 42). The paying-side debit exists only for ₹282 (PayZapp, unmatched). `linkPaymentIfTransfer` (`:690-712`) can only mark a statement paid when the card account is known, so the 5 no-account Slice rows never reduce any card's due.
- Slice savings ↔ Emergency fund transfers (₹11,000, ₹8,000) have no representation.

## 6. Export gaps (secondary) [C]

- `raw_alert_text` and `parser_version` are hard-coded empty for transactions (`CsvLedgerExporter.kt:60-61`), though `listTransactionsForSync` already joins `captured_alerts.normalizedText` (`TransactionInboxDao.kt:334`). This is why I could not see the text behind the 84 transactions. For parser debugging this is the most useful gap.
- Only reviewed transactions are exported, so pending Inbox candidates and flagged duplicates are absent, and `is_reviewed` is hard-coded `true` (`:54`).
- `TransactionExportRow` (`TransactionExportRow.kt:3-24`) has no category, note, tags, `isTimeUnknown`, or `matched_pattern_id`. Category isn't exported even though categories are the main thing you review.
- Unmatched export (`TransactionInboxDao.kt:401-417`) has no dismissed flag, no matched-pattern or "financial candidate" reason, and sends `merchant_or_title` as the notification title.
- Alert text includes personal data: phone numbers, email, a UPI ID, and chat text from a WhatsApp group (see section 2). Mask at capture or at export.

## Fixes with fixtures

Test fixtures must be synthetic (privacy rule), so these use fake digits and names.

### A. `axis-upi-debit` and merchant quality (Sonnet)
**Shipped with H3 (parser hygiene).** `axis-upi-debit` uses word-bounded `to`/`at`, keeps an `RRN` as the reference, and no longer forces AXIS or UPI (the sender or body names the bank; "UPI" in the text sets the channel). Merchants may contain `*`, and `MerchantNames` strips a known gateway prefix (shared with `PossibleDuplicateMatcher`). Not done: Title-Case merchants (left out of the A + H3 list in the updated fix order; merchant keys and rules already ignore case) and moving the rule lower. Fixtures in `RegexTransactionParserTest` use synthetic text.
Fix: in `IndianBankTransactionPatterns.kt:151` use `\bupi\s+to|\bto\b|\bat\b`; drop the hard-coded `bankCode="AXIS"` and `channel=UPI` unless the text mentions Axis/UPI; move it below the specific rules; add `referenceGroup` for `RRN`. Add `*` to the merchant char class (`:10`); strip gateway prefixes (`RAZ*`, `RSP*`, `PYU*`, `PAYTM*`) and Title-Case in `cleanMerchantName` (`RegexTransactionParser.kt:294-300`).
Fixtures:
- `Rs. 30.00 debited via UPI Transaction Date 19-Nov-26 To SAMPLE TRANSPORT LIMITED RRN 123456789012 Best,` → merchant `Sample Transport Limited`, ref `123456789012`, no `at` capture.
- `Rs 20,000.00 debited. For any related queries please reach out to SAMPLE FUND` → merchant must not start with "ed queries".
- `Rs. 1349.00 has been debited from your HDFC Bank Credit Card ending 1234 towards RAZ*sample shop on 01 Nov, 2026 at 15:38:46.` → HDFC, merchant `Sample Shop`.

### B. New patterns (Sonnet)
- ICICI SMS credit `ICICI Bank Account XX123 credited:Rs. 17,337.95 on 12-Nov-26. Info NEFT-IN226…-SAMPLE. Available Balance is Rs. 17,347.62.` → CREDIT, ICICI, last digits `123`, balance.
- ICICI SMS IMPS `ICICI Bank Acct XX123 debited with Rs 17,000.00 on 12-Nov-26 & Acct XX456 credited.IMPS:600000000001.` → DEBIT (candidate TRANSFER), ref `600000000001`, counterparty digits `456`.
- ICICI iMobile email `online IMPS payment of Rs. 17,000.00 towards SAMPLE NAME on Nov 12, 2026 at 04:44 p.m. from your ICICI Bank Savings Account XXXX0123. The Transaction ID is 600000000001.` (must parse `p.m.`).
- SBI NEFT email `Credited to Your A/c: XX1234 Amount: INR 15,360.50 UTR No.: SAMPLE000001 Date: 27/10/2026 Sent by: SAMPLE CO PVT LTD`.
- HDFC SMS `Spent Rs.497.88 On HDFC Bank Card 1234 At SAMPLE CAB On 2026-10-31:08:19:32.Not You?` (time must parse).
- HDFC SMS `Online Payment of Rs.8642 vide Ref# SAMPLE1 was credited to your card ending 1234 On 25/NOV/2026`.
- Slice email `We've received your repayment of ₹2,730 for the slice credit card.`
- PayZapp `Your payment of Rs.282 to PZ HDFC CC BILLPAY UPI was successful.`
- Navi `Received ₹13 from SAMPLE LIMITED Deposited in your State Bank of India account.`
- Amazon Pay `Rs 534.00 was paid on Amazon.in` and `Your payment of ₹ 799.0 to Sample Cafe Private Limited was successful`.
- Gmail bundle: listener test with `EXTRA_TEXT_LINES = ["slice ₹60 spent on your credit card","slice ₹26 spent on your credit card"]` → 2 parsed candidates, or 2 unmatched with `FLAG_GROUP_SUMMARY` handled.

### C. Noise filter (Sonnet)
- Fixture: `Mode of Payment Prepaid … Total Amount ₹1847.0` (AJIO-style) → not a financial candidate. Use `\bpaid\b`-style boundaries in `RegexTransactionParser.kt:204-223` and the verb lists (`:372-406`).
- JioMart `Your ₹300 wallet balance is waiting!` → not a candidate. Add an allowlist or denylist by package/title.

### D. Date-only time (Sonnet)
`parseOccurredAt` (`:141-159`): if parsed date == IST date of `postedAtEpochMs`, use the posted time and set `isTimeUnknown=false`. Fixture: `Rs.70.00 spent on your credit card xx1234 at SAMPLE SHOP on 22-Oct-26.` posted `2026-10-22T09:20:52Z` → `occurredAt = 2026-10-22T09:20:52Z`.

### E. Dedupe (Opus)
**Shipped.** Every alert, matched or not, keeps the key-based fingerprint, and the same package, title and text under a new key within ±60 s (`findAlertRepost`) counts as the same alert (a fixed 60 s bucket was dropped in review: it split pairs at a minute edge and stopped merging same-key re-posts); `PossibleDuplicateMatcher` matches rows with no account by the same source bank (a date-only row then needs a merchant on both rows) and strips known gateway prefixes (`RSP*`, `RZP*`, `PYU*`, …) and legal suffixes before comparing merchants; CASHBACK / REPAYMENT captures with no account wait in Inbox. The reference match already worked without an account. Not done here: Gmail `FLAG_GROUP_SUMMARY` / `EXTRA_TEXT_LINES` handling (moved to H3 with the Slice Gmail pattern) and the Axis RRN reference (group A). Fixtures are in `AlertFingerprintTest`, `PossibleDuplicateMatcherTest`, `MoneyInSignalsTest`, and `TransactionInboxDaoTest` (re-post capture).

- Fingerprint on (package, title, text, 60-second bucket), without the notification key (`:915-926`); also apply to unmatched alerts.
- Allow account-less dedupe (bank + amount + type + ±120 s + merchant/reference) and match by `reference`/RRN/IMPS ref/UTR first, across SMS ↔ email ↔ app.
- Normalize merchant in `isSimilarMerchant` (strip gateway prefixes/legal suffixes).
- Don't auto-approve CASHBACK/REPAYMENT rows with no account.
- Fixtures: the same Gmail text posted with two different keys within 1 s → one alert; HDFC email (merchant `SAMPLE SHOP`) + HDFC SMS (`RSP*SAMPLE SHOP`) for the same ₹/time → one flagged pair; date-only row + timed row same day, same account → flagged.

### F. Accounts and transfers (Opus)
- Resolve an account when digits are absent and there is exactly one active account for (bankCode, kind) (`RoomTransactionInboxRepository.kt:228-235`, `AccountMatcher.kt:97-119`).
- Compare last digits by suffix (`415` ↔ `0415`).
- Detect own-account transfers: IMPS/NEFT reference present on both a debit on account A and a credit on account B → `TRANSFER` with `transferCounterpartyAccountId`; also detect own name in the counterparty. Slice repayment → card account.
- Offer to merge AXIS ••7878 into SLICE ••7878.
- Fixtures: ICICI IMPS debit (`XX123` → `XX456`, ref `600000000001`) plus SBI credit `…credited by Rs.17,000 … (IMPS Ref# 600000000001)` on ••0456 → 1 transfer, not income. Slice repayment SMS with one Slice card → card account assigned.

### G. Export (Sonnet)
Join `captured_alerts` for transactions to export `raw_alert_text` and `parser_version`; add `category_id`, `note`, `tags`, `is_time_unknown`, `possible_duplicate_of_id` for pending rows; add an optional "include pending" flag.

## Suggested Cursor prompts

**Group A + B + C + D + G (small pattern/parse/export additions): Sonnet 5.5 · medium · build.** One PR per group, branch `fix/<slug>`, per AGENTS.md.
> Read `AGENTS.md`, `mobile/AGENTS.md`, `mobile/docs/transaction_parser.md`. In `IndianBankTransactionPatterns.kt` and `RegexTransactionParser.kt` fix `axis-upi-debit` (word boundary on `at`, no forced AXIS/UPI, add RRN reference), add `*` to the merchant char class, strip gateway prefixes and Title-Case merchants. Then add patterns for: ICICI savings SMS credit and debit-with, ICICI iMobile IMPS email, SBI NEFT email, HDFC card SMS `Spent Rs.N On HDFC Bank Card NNNN At X On yyyy-MM-dd:HH:mm:ss`, HDFC `Online Payment of Rs.N … credited to your card ending NNNN`, Slice repayment email, PayZapp `Your payment of Rs.N to X was successful`, Navi `Received ₹N from X Deposited in your … account`, Amazon Pay `Rs N was paid on Amazon.in`. Support `p.m./a.m.` and ISO `yyyy-MM-dd:HH:mm:ss`. Use synthetic fixtures only (privacy-fixtures rule) and add unit tests in `RegexTransactionParserTest.kt`. Update `mobile/docs/supported_transaction_patterns.md`. Don't touch dedupe, accounts or the listener.

Noise filter and date-only (separate small PR, Sonnet 5.5 · medium · build):
> Make `hasTransactionSignal` use word boundaries (`\bpaid\b`, `\breceived\b`) and add negative signals for "prepaid", "order confirmed", "shipped", "wallet balance". In `parseOccurredAt`, when the parsed date equals the IST date of `postedAtEpochMs`, return the posted time and `isTimeUnknown=false`. Add tests.

Export (Sonnet 5.5 · medium · build):
> In `CsvLedgerExporter` and `TransactionInboxDao.listReviewedTransactionsForExport`, join `captured_alerts` to export `raw_alert_text` and `parser_version` for transaction rows; add `category_id`, `note`, `tags`, `is_time_unknown`. Update `mobile/docs/csv_export.md` and `CsvLedgerExporterTest`.

**Group E (dedupe, listener group summaries, fingerprint): Opus 5.5 · medium · plan-then-build.** Plan first, then build after approval. Land this before the "twin" patterns in Group B.
> Plan, then implement: (1) change `createFingerprint` to (package, title, text, 60 s bucket) without notification key; ignore `FLAG_GROUP_SUMMARY` duplicates or split Gmail `EXTRA_TEXT_LINES` summaries into one input per line; (2) rework `PossibleDuplicateMatcher` to allow account-less matches, prefer reference/RRN/UTR/IMPS-ref, normalize merchants; (3) don't auto-approve CASHBACK/REPAYMENT with no account; (4) keep the Room migration safe (schema version, tests). Include tests that two Gmail posts of one email produce one alert, and SMS+email of one event produce one flagged pair.

**Group F (accounts + transfer linking): Opus 5.5 · medium · plan-then-build.**
> Plan, then implement: resolve accounts when digits are missing (unique bank+kind) and match digits by suffix; add TRANSFER detection by shared IMPS/NEFT reference across accounts and set `transferCounterpartyAccountId`; add own-name detection; link card repayments to the card account so `linkPaymentIfTransfer` works. Add a merge-accounts action for duplicate cards. Provide a Room migration plan and tests.

If you want to implement something yourself in Kotlin: the `at` → `\bat\b` word-boundary fix in `IndianBankTransactionPatterns.kt:151` is a one-line change you can test with one new unit test.

## Files and caveats

- Working files: `/workspace/reports/ftracker/parser-accuracy-work/` (`port.py` = Python port of the patterns; `unmatched_classification_masked.csv` = a/b/c class per unmatched alert, no raw text; `unmatched_labels.json`).
- Limits: transaction rows have no raw text, so merchant causes for tx 61 and 64/65, the WhatsApp cashback rows, and why rows 22/23 carry AXIS are inferred, not seen. Exact notification-to-parse mapping for the 84 reviewed rows should be confirmed once the export includes raw text (Group G).
- All names of other people are masked as "a person"; own name appears only as the truncated `VISHAL KUM`. Account numbers are shown as last 3–4 digits; references and phone numbers are masked or omitted.

## Addendum (2026-11-28, Harsh): "Axis ••7878" is the Slice card
Harsh confirmed card ••7878 is his Slice credit card, not Axis. The `axis-upi-debit` catch-all forces bank AXIS on Slice UPI alerts, creating a phantom Axis ••7878 account. Fix: anchor `axis-upi-debit` to Axis sender/text, let Slice UPI alerts hit the Slice pattern, and add a one-time migration (or manual merge) moving AXIS ••7878 transactions to the Slice ••7878 account.

---

# Addendum 2 (2026-11-29): repayments, billing cycle, card/merchant attribution, metadata storage

Scope: Harsh's 2026-11-29 message ("repayment doesn't reflect… billing cycle… card and merchant name wrongly parsed… save all the metadata… payer and receiver"). Same inputs as above: Nov 27 export (233 rows), `origin/main` @ `380af47` read in a detached worktree (nothing modified, committed or pushed). I didn't run the app or the emulator. Evidence tags are the same: **[D]** = export, **[C]** = code (file:line on `380af47`), **[I]** = inferred. Account numbers are masked to the last 4 digits.

Work files added: `parser-accuracy-work/statement_patterns_current_port.py` (the 4 current statement regexes run on every export row), `proposed_statement_repayment_patterns.py` (prototype regexes for the real shapes), `repayment_due_simulation.py` (replays the real capture order through the current linking rules).

## Verdict (addendum)

Repayments and billing cycles don't work for Harsh's cards at all. This is structural, not cosmetic.

1. **No card statement has ever been created from his notifications.** All 14 bill/statement alerts (CRED "smart statement", BHIM "bill … generated") are still unmatched, and the 4 statement regexes match **0 of 233** rows. Notification parsing is the only code path that creates `card_statements`, so there are no due dates, no min due, no outstanding, no "Mark paid" target, and no due reminders. [D][C]
2. **Even if statements parsed, repayments would still land wrong.** I replayed his real Oct–Nov sequence through the current linking code. HDFC would show **₹282 overdue (due Nov 12)** and Slice **₹5,616.95 overdue (due Nov 28)**, though both were paid. The ₹8,642 HDFC payment would be applied to the old ₹282 bill, and the other ₹8,360 would be thrown away. [C], simulated on [D]
3. **Card attribution depends on the channel.** Gmail-sourced rows are attributed correctly only **8 of 33** times (24%). SMS rows are correct 26 of 31 times. WhatsApp rows are 0 of 14. Overall, **44 of 84** transactions have a wrong, phantom or missing account, or a bank code that disagrees with the account. [D]
4. **Only 28 of 84 merchant names are usable as stored.** The rest are empty (25), garbage (20), own name (5), wrong field (2), truncated (2), issuer name (1) or test data (1). [D]
5. **Most of the "metadata" Harsh wants is never extracted.** UTR/RRN/IMPS refs, the counterparty account, sender IFSC, payer VPA, order/transaction IDs and the SMS sender header all reach the phone, but only `reference` (23 of 84 rows) and the last 4 digits survive into `transactions`. The raw text is kept in `captured_alerts`, so a backfill is possible without new captures. [D][C]

## New ranked issues

| # | Sev | Issue | Rows / ₹ (from the export) | Evidence | Fix (model · mode) |
|---|---|---|---|---|---|
| N1 | **Blocker** (cards/due journey) | No real statement/bill shape parses, so `card_statements` stays empty. No dues, min due, reminders or mark-paid. | 14 alerts = 3 real cycles: HDFC ••1994 ₹282 due Nov 12; HDFC ••1994 ₹8,642 due Dec 13; Slice ••7878 ₹5,616.95 due Nov 28 | [D][C] | **H1** Sonnet 5.5 · medium · build |
| N2 | **High** | Repayment→statement linking is order-dependent, picks the wrong statement, discards overpayment, and has no statement dedupe | Same 3 cycles; 2 of 3 would show "overdue" after paying | [C] + simulation | **H2** Opus 5.5 · medium · plan-then-build |
| N3 | **High** | Slice repayments have no account, so they reduce nothing | 5 rows, ₹12,833.95 | [D][C] | H1 (resolve) + H2 |
| N4 | **High** | Utilization = all-time ledger net, not cycle-based; skewed by the issues above | Slice ••7878 "used" = ₹14,549.86 by ledger vs ≈₹2,656 net of repayments; HDFC ••1994 "used" ₹2,991.18 includes a duplicated ₹3,018 | [D][C] | H2 |
| N5 | **Medium** | No billing-cycle model: `statementDateEpochMs` is always null, there is no period or cycle on the account, and the due date is stored at UTC midnight | all cards | [C] | H2 (migration) |
| N6 | **High** | Card attribution is systematically wrong on the email path (deep dive below) | 44 of 84 rows | [D][C] | Group A + **H3** Sonnet; Group F Opus |
| N7 | **Medium** | Merchant quality: 56 of 84 rows not usable; the raw payee string isn't kept, so corrections can't be learned | 56 rows | [D][C] | Group A + **J** Opus |
| N8 | **Medium (latent High)** | Slice puts a zero-width non-joiner (U+200C) inside amounts (`Rs. 11,‌000`). The amount regex stops at it, so `11,000` parses as **₹11**. | 8 alerts (Slice transfers, a Razorpay email); unmatched today, but fires once those patterns exist | [D][C] | **H3** Sonnet |
| N9 | **Low** | An adb test notification sits in the real ledger: `com.android.shell`, "TESTMERCHANT" ₹124 on Slice ••7878, dated Jul 15 and counted in utilization | 1 row | [D] | Delete it in the app; H3 can drop `com.android.shell` in release builds |
| N10 | **Product** | Transaction metadata (payer/payee identifiers, refs, sender, channel) isn't stored | all | [D][C] | **J** Opus 5.5 · medium · plan-then-build |
| N11 | **Low** | `card_statements` isn't in the CSV, and parsed statement alerts drop out of the unmatched export, so dues can't be audited from an export | n/a | [C] | Group G Sonnet |

## A. Repayments (topic 1)

### What the export shows [D]
| Card | Repayment event | In ledger? | Account on the row | Paying side captured? |
|---|---|---|---|---|
| HDFC ••1994 | ₹282 on Oct 24 (PayZapp "PZ HDFC CC BILLPAY") | Yes, CREDIT ₹282 (HDFC SMS) | HDFC ••1994 ✓ | PayZapp alert unmatched; paying bank unknown |
| HDFC ••1994 | ₹8,642 on Nov 25 (via CRED, UPI, UTR …0043) | Yes, CREDIT ₹8,642 (SMS, created Nov 25 10:01 IST) | HDFC ••1994 ✓ | CRED confirmation unmatched (×2); the HDFC `Online Payment of Rs.8642 vide Ref#… credited to your card ending 1994` SMS (Nov 26) is also unmatched |
| Slice ••7878 | ₹2,730 (Nov 1), ₹1,881, ₹1,584 (Nov 2, 00:30 IST), ₹1,022 (Nov 2) | Yes, 4 CREDIT rows from Slice SMS | **none** | No; no bank debit alert for any of these |
| Slice ••7878 | ₹5,616.95 on Nov 13 (via CRED, UTR …0301) | Yes, CREDIT (Slice SMS) | **none** | CRED confirmation unmatched |
| Slice ••7878 | the same 5 events as Slice **emails** ("We've received your repayment of ₹…") | 7 alerts unmatched (one posted 3×) | n/a | n/a |

So 7 repayment events reach the ledger. The 2 HDFC ones land on the card. The 5 Slice ones (₹12,833.95) land on **no account**.

### Why repayments don't "reflect" [C]
1. **Nothing to reflect against.** `linkPaymentIfTransfer` (`RoomTransactionInboxRepository.kt:690-712`) only updates `findOpenStatement(cardAccountId)` (`AccountDao.kt:243-253`). With no `card_statements` rows (section B), it returns at `:699` every time. Accounts shows no outstanding (`AccountMetrics.kt:75-87`: outstanding is `null` without an open statement).
2. **Slice repayments are account-less.** `slice-credit-card-repayment` (`IndianBankTransactionPatterns.kt:243-253`) has no instrument group, and the SMS has no digits. `persistParsedResult` resolves an account only when digits exist (`RoomTransactionInboxRepository.kt:228-235`). `isCreditCardRepayment` returns false without an account (`:715-716`). Harsh has exactly one Slice credit card, so the match is unambiguous.
3. **They're still classified correctly.** `MoneyInSignals.isRepayment` (`MoneyInSignals.kt:77-81`) matches "repayment" / "credited to your card". So these rows get the `repayment` tag and category and are auto-approved (`:59-61`, `RoomTransactionInboxRepository.kt:275-277`). Home labels them "Card repayment" (`HomeUiModels.kt:86-95`), and `PeriodSpend` doesn't count them as spend or income. The category layer works; only the card/due layer fails.
4. **Utilization only partly works.** `AccountMetrics.usedCreditMinor` (`:217-239`) falls back to the **all-time** `ΣDEBIT − ΣCREDIT` on the account (`:232`, `afterEpochMs = null`). HDFC repayments do reduce HDFC usage. Slice repayments don't, because they have no account. Ledger numbers if a limit is set:
   - **Slice ••7878:** "used" = ₹14,549.86 (17 debits, 0 credits). Real is roughly ₹14,549.86 + ₹940 (sitting on the phantom AXIS ••7878 account) − ₹12,833.95 = **≈₹2,656** (this still includes the ₹124 test row and the ₹370 manual row).
   - **HDFC ••1994:** "used" = ₹2,991.18. Without the duplicated ₹3,018 SmartEMI row it is ≈₹0, which matches "Nov bill fully paid".
5. **Paying-side debits are almost never captured.** SBI ••2684 has **0 debits** in the ledger (13 credits, ₹152,694.55), and none of the CC payments has a bank debit alert in the export. The repayment can't be shown as a transfer from your bank to your card, only as a credit on the card. [D] Whether SBI debit alerts are switched off is unknown; see "uncertain".

### Simulation: statements parsed, current linking [C, data D]
`repayment_due_simulation.py` replays the real order:
- Oct 24 16:21 IST: ₹282 HDFC payment arrives **before** the Oct statement alert (21:21 IST), so nothing is linked. The statement is inserted OPEN, **twice** (WhatsApp posted it twice; statements are unique only by `sourceAlertId`, `CardStatementEntity.kt:20`).
- Nov 13 06:31 IST: Slice ₹5,616.95 payment arrives **5 hours before** the BHIM "bill generated" alert (11:58 IST), so nothing is linked even with an account. The statement is inserted twice.
- Nov 24–25: the HDFC ₹8,642 statement alert is posted **9 times** (CRED + "WhatsApp CRED:" repeats), giving 9 OPEN rows.
- Nov 25 10:01 IST: the ₹8,642 payment goes to the **earliest-due** open statement (the Oct ₹282 row, `AccountDao.kt:248-250`). It is capped at `totalDue` (`RoomTransactionInboxRepository.kt:708`), so **₹8,360 is discarded**.
- **Result on Nov 29:** HDFC shows ₹282 due Nov 12, now overdue, with 10 open rows. Slice shows ₹5,616.95 due Nov 28, now overdue. Both are false.

### Fix (H1 + H2)
- **H1 (Sonnet, patterns only):**
  - Add `slice-credit-card-repayment-email`: `received your repayment of ₹N for the slice credit card`.
  - Add `hdfc-card-payment-credited` SMS: `Online Payment of Rs.N vide Ref# R was credited to your card ending NNNN`, with the reference kept.
  - Add `cc-bill-payment-confirmation` (CRED): `credit card payment was successful … <issuer> •••• NNNN … amount paid ₹N … credited to card <date> … UTR No.: U`. Treat it as *evidence of the same repayment*, linked by amount + card + day, not as a second credit.
  - Add PayZapp `Your payment of Rs.N to PZ HDFC CC BILLPAY` as a BILL_PAYMENT debit when a bank account is known.
  - When a repayment has no digits, resolve the issuer's unique active CREDIT_CARD (bank `SLICE`, kind CREDIT_CARD).
  - My Python prototype matches all 5 Slice repayment emails, the HDFC SMS, and both CRED confirmations (`proposed_statement_repayment_patterns.py`).
- **H2 (Opus):** replace the "add to earliest open statement" rule:
  1. On statement insert, upsert by `(accountId, dueDate, totalDue)` so reposts don't create new rows.
  2. On statement insert, apply already-captured repayments for that card with `occurredAt` ≥ statement date (or ≥ previous due date when the statement date is unknown).
  3. On repayment, apply to the **latest** open statement whose statement date ≤ payment date. Carry any excess as a card credit instead of discarding it.
  4. Recompute status from the sum of linked payments rather than incrementing, so undo and replays stay idempotent. One way is a `statement_payments(statementId, transactionId, amountMinor)` link table.

## B. Billing cycle (topic 2)

### Promised vs code vs export
| Field | Docs promise | Code | Export / reality |
|---|---|---|---|
| Total due | "Credit-card statement notifications create `card_statements` with total due, min due, and due date" (`mobile/docs/transaction_parser.md:303`; AGENTS.md:97) | `parseStatement` `RegexTransactionParser.kt:45-69`, 4 regexes `:349-366` | **0 of 233 rows match.** The 14 real bill alerts are all unmatched [D]. Unmatched export = `hasParsedTransaction = 0` (`mobile/docs/csv_export.md:60`), so these were not parsed. |
| Due date | same | `dueDateToken` `:342-343` only accepts `d MMM yyyy` / `d/M/y` shapes; formatter list `:73-90` | Real shapes: `November 12, 2026`, `December 13, 2026` (CRED), `2026-11-28` (BHIM). None supported. |
| Min due | "scraped via `min… due` or MAD" (`transaction_parser.md:273`) | `:368-370` | None of Harsh's alerts include a min due. Only a PDF/email statement would have it. |
| Statement date | `card_statements.statementDateEpochMs` exists (`CardStatementEntity.kt:31`) | **hard-coded `null`** at `RegexTransactionParser.kt:65` | Available in the data: the CRED payment email says "latest statement detected bill amount 22nd November, 2026 8,642.00"; CRED says "October's/November's statement"; BHIM "now generated" is the statement day (Nov 13). |
| Statement period / cycle length | not promised for notifications. The web PDF import parses "Statement Period: dd/mm/yyyy to dd/mm/yyyy" (`web/src/lib/statements/hdfc_credit_card_parser.ts:4-5, 82-84`) | The phone uses the period only as the reconcile window (`RoomTransactionInboxRepository.kt:969-975`). No `card_statements` row is created from a PDF import, and `AccountEntity` (`AccountEntity.kt:14-30`) has no statement-day, due-day or grace field. | Derivable: HDFC statement ~22nd, due ~13th next month (≈21 days); Slice statement 13th, due 28th ("Due in 15 days"). |
| Statements with no digits | n/a | dropped when `lastDigits == null` (`RoomTransactionInboxRepository.kt:199-201`) | BHIM "SLICE Credit Card" bill has no digits, so it would be dropped even once it matches. |
| Due-date timezone | AGENTS.md: statement-day matching uses IST | due date stored as **UTC** midnight (`RegexTransactionParser.kt:96`), 5.5 h before IST midnight | Low impact; reminders and "overdue" flip at 05:30 IST instead of 00:00. |
| Where it's used | Home (due card), Accounts (outstanding, due pill, Mark paid + Undo), Card detail statements, due reminders 7/3/0 days (`StatementDueScheduler.kt`), web due timeline | All read `card_statements` | Empty, so all of these are blank or hidden for Harsh's real cards. The UX audit passed these only with the synthetic "HDFC statement" adb fixture (`real-user-ux-audit.canvas.tsx:117, 181`). |

**Cycle reconciliation is impossible today.** For HDFC's Nov bill (₹8,642), the ledger's HDFC debits Oct 24–Nov 22 are ₹9,896.18 (counting the ₹3,018 once), or ₹8,897.18 after the ₹999 refund. That leaves ₹255.18 unexplained, either from a cycle-boundary row or the SmartEMI conversion. Without a stored statement date or period, the app can't say which rows a bill covers. [D][I]

### Fix
- **H1 (Sonnet), statement shapes:**
  - `cred-smart-statement`: `statement for your <Bank> XXXX-NNNN … <Month>'s statement … Bill amount: ₹N … Due date: <Month d, yyyy>`.
  - `bill-generated` (BHIM/issuer): `Credit Card bill from <ISSUER> Credit Card of ₹N is now generated. Due in K days yyyy-MM-dd`. Here the statement date = post date and the due date = the given date.
  - Add the `MMMM d, yyyy`, `MMM d, yyyy`, `yyyy-MM-dd` and `d'st|nd|rd|th' MMMM, yyyy` formats, and parse in IST.
  - When there are no digits, resolve the issuer's single card.
  - Dedupe statements by `(account, dueDate, total)`.
  - Skip SmartEMI "Bill of Rs. N as on … eligible for conversion to EMI" (a promo, not a bill).
  - The prototype matches all 12 CRED + 2 BHIM alerts and yields exactly the 3 real cycles.
- **H2 (Opus, migration v15→v16):**
  - Add to `card_statements`: `periodStartEpochMs`, `periodEndEpochMs`, `sourceKind` (NOTIFICATION/PDF/MANUAL), and a dedupe key.
  - Add to `accounts`: `statementDay`, `dueDay` or `graceDays`, and `cycleSource` (LEARNED/USER). Learn them from 2 or more statements, with the user able to edit.
  - Let the PDF import upsert a statement row from its period, and from total/min due once the parser reads them.
  - Compute utilization as `(last statement total − payments since) + (unbilled debits − credits since statement date)` and show which basis is used (this answers open question 1 in `docs/features/feature-credit-utilization-awareness.md:92`).
  - Add a manual "Add statement" form for cards with no alerts.

## C. Card and merchant attribution, deeper (topic 3)

### Card attribution by source [D]
| Source | Tx rows | Correct account + bank | Wrong |
|---|---|---|---|
| SMS (Google Messages) | 31 | 26 | 5: Slice repayments, no account |
| Gmail | 33 | **8** | 25: 18 phantom AXIS ••7878, 4 bank code ≠ account (2 HDFC ••1994 rows coded AXIS+UPI on a card spend, 2 Slice ••7878 rows coded AXIS), 3 with no account (₹20,000 "Axis Mutual Fund", ₹799 Grey Soul Coffee via Amazon Pay, ₹11,000 "club facility") |
| WhatsApp | 14 | 0 | 14 with no account (5 "ICICI" from body text, 9 no bank) |
| BHIM/UPI app, manual, adb | 6 | 6 | 0 (one is the adb test row) |
| **Total** | **84** | **40** | **44** |

The same Slice card is right when the alert arrives by SMS (`slice-credit-card-spent`, 14 rows) and wrong when it arrives by Gmail (20 rows). HDFC is the reverse: its email parses (`hdfc-credit-card-debit`, 7 rows), but all 7 HDFC SMS fail.

### Systematic causes, with exact rules [C]
| # | Cause | Where | Effect in data |
|---|---|---|---|
| C1 | `axis-upi-debit` hard-codes `bankCode = "AXIS"`, `channel = UPI`, and its alternation `(?:upi\s+to\|\bto\b\|at)` has an unbounded `at` | `IndianBankTransactionPatterns.kt:148-158` (regex `:151`) | 25 Gmail rows coded AXIS; 20 garbage merchants (`e 19-Nov-26 To … RRN … Best`, `ed queries…`, `use the club facility`) |
| C2 | The pattern's `bankCode` beats any sender evidence: `pattern.bankCode ?: detectBankCode(...)` | `RegexTransactionParser.kt:124` | The Gmail title "slice" and SMS header `VA-SLCBNK-S` are ignored whenever a hard-coded pattern matches |
| C3 | `slice-credit-card-spent` only knows the SMS wording `spent on your credit card NNNN at X` | `IndianBankTransactionPatterns.kt:61-75` | Slice Gmail UPI-on-credit emails fall through to C1. Gmail "N new messages / slice ₹60 spent on your credit card" bundles (5 lines, ₹183) have no pattern and no bundle split (`FtrackerNotificationListener.kt:50-82` joins `EXTRA_TEXT_LINES`) |
| C4 | `detectBankCode` is substring-based: aliases first, then `contains("HDFC","AXIS","SBI","ICICI",…)` in list order | `RegexTransactionParser.kt:258-264`, lists `:418-436` | WhatsApp promo text containing "ICICI" makes 5 rows ICICI. "AXIS MUTUAL FUND" would code AXIS even after C1 is fixed. Only `SLCBNK` is an alias; `HDFCBK`, `ICICIT`, `SBIINB`/`SBIUPI`, `AXISBK` DLT headers aren't used as a first-class signal |
| C5 | Account key = `(bankCode, lastDigits, kind)` unique, and `AccountMatcher.findMatch` requires equal bankCode | `AccountEntity.kt:10`; `AccountMatcher.kt:100-104` | A wrong bank creates a new phantom account (AXIS ••7878) instead of attaching to SLICE ••7878 |
| C6 | No digits means no account, with no "unique card for issuer" fallback | `RoomTransactionInboxRepository.kt:228-235`; `AccountMatcher.kt:44` | 22 rows with no account (14 WhatsApp, 5 Slice repayments, 3 Gmail) |
| C7 | Last digits taken verbatim (`XX415` gives `415`, `XXXX0415` gives `0415`) and compared with `==` | `RegexTransactionParser.kt:119`; `AccountMatcher.kt:100-104` | Latent: ICICI SMS and email would create two accounts |
| C8 | Zero-width non-joiner not stripped before matching amounts | `normalizeText` `RegexTransactionParser.kt:195-202` (NFKC keeps U+200C); `parseAmountMinor` `:225-231` | `Rs. 11,‌000` becomes "11," and then **₹11** (8 Slice/Razorpay alerts contain U+200C) |

### Merchant names by outcome [D] (84 tx rows)
| Outcome | Rows | Examples | Cause |
|---|---|---|---|
| Usable | 28 | UBER INDIA SYSTEMS, Swiggy Instamart, Dmart, FIEL PRIVATE LIMITED | — (casing and alias inconsistencies remain: `HEADPHONE ZONE PRIVATE LIMITED` vs `Headphone zone`, `Instamart` vs `Swiggy Instamart`) |
| Empty | 25 | 14 WhatsApp cashback, 5 Slice repayments, 3 HDFC card credits, 2 BHIM credits, 1 Slice savings IPO debit | Patterns have no merchant group (`IndianBankTransactionPatterns.kt:243-267, 299-309`); repayments should read "Card repayment · Slice ••7878" |
| Garbage | 20 | `e 21-Nov-26 To Madurai express RRN …3665 Best` | C1 |
| Own name | 5 | `VISHAL KUM` (IMPS from own ICICI ••0415) | No own-account or own-name detection |
| Wrong field | 2 | `SmartEMI` ×2 (₹3,018, really `PYU*Flipkart`) | Merchant char class lacks `*` (`:10`), so `towards PYU*Flipkart` can't match and the lazy regex slides to a later "to SmartEMI" in the HDFC email [I, strong] |
| Truncated | 2 | `GROWW INVE` (SBI IMPS SMS, 10 chars), `AMAZON PAY INDIA PRIVA` (HDFC caps at 22 chars) | Bank-side truncation. Only fixable via alias lookup (section D) |
| Issuer as merchant | 1 | `slice` ₹999 Oct 26 on Slice ••7878 | Probably a Slice fee or membership; raw text isn't exported [I] |
| Test data | 1 | `TESTMERCHANT` ₹124 (adb, `com.android.shell`) | N9 |

Gateway descriptors seen in the twins: `RAZ*`, `RSP*`, `PYU*` (7 alerts). Neither `cleanMerchantName` (`RegexTransactionParser.kt:294-300`) nor `isSimilarMerchant` (`PossibleDuplicateMatcher.kt:54-68`) strips them.

### Fix (H3, Sonnet; in addition to Groups A and F above)
**Shipped with A.** A trusted sender (an SMS sender id as the title, or any title from an SMS or email app) wins over a pattern's bank (the bank confidence bonus is dropped when they disagree), then the pattern, the app package, and the body with word-bounded names, payee-side names ("to AXIS MUTUAL FUND", not "to your") skipped. U+200B–U+200D/U+FEFF are stripped. `slice-gmail-spent` reads the Slice email subject. A group summary with `EXTRA_TEXT_LINES` is skipped while one of its emails shows on its own, else split into one input per line (`NotificationBundle`, ids stable across re-posts of one bundle, new per bundle). `com.android.shell` is ignored unless the app is debuggable. Not done: the C7 last-digit length, a one-time merge of an existing phantom AXIS account (group F), and the Amazon Pay bundle pattern (group B).
- **Sender header first.** Map the DLT header in the SMS title (`*-HDFCBK-*`, `*-ICICIT-*`, `*-SLCBNK-*`, `*-SBI*-*`, `*-AXISBK-*`) and the Gmail sender display name (`slice`, `HDFC Bank InstaAlerts`, `customernotification@ici…`, `neftinfo.itps`) to a bank. Let that override a pattern's hard-coded `bankCode` when the two disagree, and drop confidence when they do.
- Use word-boundary bank matching in `detectBankCode` (`\bAXIS\b BANK`), and ignore bank names that follow "to"/"towards" (payee side).
- Add a Slice Gmail spend pattern. Split Gmail `EXTRA_TEXT_LINES` bundles into one input per line (Group E).
- Strip `\u200B-\u200D\uFEFF` in `normalizeText`.
- Ignore `com.android.shell` in release builds.
- Synthetic fixtures for each (privacy rule).

## D. Metadata storage proposal (topic 4, design only)

### What's available vs what's stored
Identifiers present in the 149 unmatched raw texts [D]. Transaction raw text isn't exported, so the 84 tx rows can't be counted:
- Card mask: 44 rows
- "Sent by"/"from NAME": 47
- Masked account `XXnnn`: 22
- Order ID: 17
- Transaction ID: 10
- UTR: 6
- IMPS ref: 5
- Counterparty account `& Acct XX684 credited`: 5
- Sender IFSC: 3
- Gateway descriptor `X*`: 7
- Payer VPA: 1 (Razorpay "Payment via …@okhdfcbank")
- SMS DLT sender header: all 23 SMS
- RRNs: inside the 18 garbage merchant strings (`reference` column empty for all 25 AXIS rows)

What Room keeps [C]:
| Table | Kept | Missing |
|---|---|---|
| `captured_alerts` (`CapturedAlertEntity.kt`) | `notificationKey`, `sourcePackage`, `title`, `text`, `normalizedText`, `postedAt`, `parserVersion`, `hasParsedTransaction`, `dismissedAt` | channel kind (SMS/email/app/WhatsApp), sender header or address, `EXTRA_SUB_TEXT` (Gmail account), group-summary flag, notification channel id, matched pattern id, every other extras candidate (the listener keeps only the **longest** one, `FtrackerNotificationListener.kt:50-82`). Gmail bodies are cut at ~1,036 chars by the notification itself [D]. |
| `transactions` (`TransactionEntity.kt:97-123`) | amount, type, channel, instrument type, last digits, `merchantName` (cleaned), one `reference`, balance, `accountId`, `transferCounterpartyAccountId` (always null), note, tags, category | raw payee string, payee/payer VPA, payee/payer account mask, IFSC, payee bank, reference *kind* (UTR/RRN/IMPS/Ref#/Txn ID/Order ID) and secondary refs, MID/TID/gateway descriptor, counterparty kind (merchant/person/own account/issuer/biller), matched pattern id, field provenance (parser/user/autofill) |
| `ParsedTransaction` (`ParsedTransaction.kt`) | the same as above | the parser never extracts these, so there's nothing to persist yet |
| CSV (`CsvLedgerExporter.kt`) | above minus category, note, tags; `raw_alert_text`/`parser_version` empty for tx (`:60-61`) | everything above, plus `card_statements` |

### Proposed design
1. **`captured_alerts` gets new nullable columns** (raw, immutable source): `channelKind` (SMS / EMAIL / BANK_APP / UPI_APP / CHAT / MANUAL / STATEMENT / DEBUG), `senderId` (SMS DLT header like `AD-HDFCBK-S`; Gmail/Outlook sender display name), `subText`, `isGroupSummary`, `extrasJson` (title, text, bigText, textLines[], subText, summaryText, conversationTitle), and `matchedPatternId`. This is the forensic record, and it keeps bundles splittable.
2. **New `transaction_facts` 1:1 table** (or columns on `transactions`; I'd use a side table to keep the hot row small and sync payloads unchanged):
   - Raw strings: `merchantRaw` (exact captured payee string before cleanup), `payerName`.
   - Payee: `payeeVpa`, `payeeAccountMask`, `payeeIfsc`, `payeeBankCode`.
   - Payer: `payerVpa`, `payerAccountMask`, `payerBankCode`.
   - Card: `cardLast4`, `cardNetwork`.
   - References: `referenceKind`, `utr`, `rrn`, `bankRef`, `orderId`, `gatewayPaymentId`, `mid`, `tid`, `gatewayDescriptor` (`RAZ`/`RSP`/`PYU`).
   - Provenance: `factsJson` (all named regex groups, for the long tail) and `fieldSourceJson` (per field: PARSER / USER / AUTOFILL + time).
3. **New `counterparties` + `counterparty_identifiers` tables** (the auto-fill memory):
   - `counterparties(id, kind MERCHANT|PERSON|OWN_ACCOUNT|ISSUER|BILLER|WALLET, displayName, defaultCategoryId, ownAccountId?, createdAt, updatedAt, deletedAt)`.
   - `counterparty_identifiers(id, counterpartyId, idType VPA|ACCOUNT_MASK+IFSC|MID|GATEWAY_DESCRIPTOR|NAME_ALIAS|SMS_SENDER, normalizedValue, source, lastSeenAt)` with a unique `(idType, normalizedValue)`.
   - Add `transactions.counterpartyId` (FK, SET_NULL).
   - Seed `OWN_ACCOUNT` entries from `accounts`: last 4 digits plus own-name aliases like `VISHAL KUM…`.
4. **How auto-fill works:**
   - *At capture:* extract identifiers and look them up in priority order: VPA > account mask + IFSC > MID > gateway descriptor + normalized name > name alias.
   - *If found:* fill `merchantName`/category from the counterparty and mark the fields AUTOFILL. If the counterparty is `OWN_ACCOUNT`, propose TRANSFER and set `transferCounterpartyAccountId` (the 5 ICICI→SBI IMPS and the ₹282 PayZapp→HDFC flow fall out of this).
   - *If not found:* create a counterparty from `merchantRaw` after cleanup (strip `RAZ*`/`RSP*`/`PYU*`, Title-Case, drop legal suffixes for matching only).
   - *When Harsh edits a merchant or category:* upsert `NAME_ALIAS` and identifier → counterparty mappings, so the next `GROWW INVE`, `AMAZON PAY INDIA PRIVA` or `RSP*HEADPHONE ZONE PRI` fills itself.
   - Offer "Apply to N similar rows" over past rows with the same identifier. Never override a USER-sourced field.
   - Dedupe (Group E) and statement matching (`StatementLineMatcher`) also use `utr`/`rrn`/`bankRef` instead of the single `reference`.
5. **Migration (Room 15 → 16, additive only):**
   - Nullable columns plus the 3 new tables with indices.
   - Backfill job: re-run the *metadata extractor only* over `captured_alerts.normalizedText` for existing transactions. The raw text is already stored for every captured row, so no new capture is needed. Fill `transaction_facts`, never touch USER fields, and log a count.
   - One-time optional merge of AXIS ••7878 into SLICE ••7878 (Harsh-confirmed).
   - Migration tests with `MigrationTestHelper`. Respect `ledger-invariants` (paise `Long`, soft delete, `updatedAt` last-write-wins). Sync: expose facts read-only in GET first; no new write endpoints.
6. **New export columns:**
   - Facts: `channel_kind`, `sender_id`, `matched_pattern_id`, `merchant_raw`, `counterparty_name`, `counterparty_kind`, `payee_vpa`, `payee_account_last4`, `payee_ifsc`, `payer_account_last4`, `reference_kind`, `utr`, `rrn`, `order_id`.
   - Ledger fields: `category_id`, `note`, `tags`, `is_time_unknown`, and `raw_alert_text` for tx.
   - A second file `card_statements.csv`.
   - Masking: identifiers masked by default (`ab***@okhdfcbank`, last 4 for accounts). Full values only behind a separate "Include sensitive identifiers" checkbox with the existing plaintext warning.
7. **Privacy:**
   - All of this stays on the phone. `allowBackup=false` is unchanged, and there is no cloud.
   - Third-party VPAs and names are personal data. Show a "Forget identifiers for this counterparty" action and a global purge.
   - Don't store noise alerts at all (Group C). Split Gmail bundles and drop the non-financial lines so work email subjects (e.g. a `[The-Fiel/fiel-app]` PR line seen in a Slice bundle) aren't kept.
   - Fixtures stay synthetic (privacy-fixtures rule). The web dashboard only sees facts during an attended Sync session.

## Updated fix order (all groups)

1. **E. Dedupe** (Opus 5.5 · medium · plan-then-build). Unchanged; still first, because H1 and H3 add twin formats.
2. **A + H3. Parser hygiene** (Sonnet 5.5 · medium · build): `\bat\b`, no hard-coded AXIS, `*` in merchants, gateway strip, ZWNJ strip, sender-header bank detection, word-boundary `detectBankCode`, Slice Gmail pattern, release-build `com.android.shell` ignore.
3. **H1. Statement and repayment shapes** (Sonnet 5.5 · medium · build): CRED smart statement, BHIM bill-generated, new date formats in IST, statement dedupe on insert, issuer-unique card resolution for digitless repayments and statements, Slice repayment email, HDFC "credited to your card" SMS, CRED payment confirmation as linking evidence, PayZapp bill-pay debit.
4. **H2. Repayment ↔ statement linking + billing cycle** (Opus 5.5 · medium · plan-then-build, Room v16): `statement_payments` link table, retroactive apply, latest-covering-statement allocation, carried excess, period/statement-date columns, learned cycle on `accounts`, cycle-based utilization, manual "Add statement".
5. **F. Accounts and transfers** (Opus 5.5 · medium · plan-then-build): as above, plus merge AXIS ••7878 into SLICE ••7878.
6. **J. Metadata + counterparties + auto-fill** (Opus 5.5 · medium · plan-then-build, same or next migration as H2/F; design them together so `OWN_ACCOUNT` counterparties drive transfer linking).
7. **B, C, D, G.** Remaining patterns, noise, times, export. G now also covers `card_statements.csv` and the new fact columns (Sonnet 5.5 · medium · build).

### Cursor prompts (new groups)
**H1 + H3 (Sonnet 5.5 · medium · build)**
> Read `AGENTS.md`, `mobile/AGENTS.md`, `mobile/docs/transaction_parser.md`. In `RegexTransactionParser.kt`: strip U+200B–U+200D/U+FEFF in `normalizeText`; add statement regexes for CRED "smart statement for your <Bank> XXXX-NNNN … Bill amount: ₹N … Due date: <Month d, yyyy>" and "Credit Card bill from <ISSUER> Credit Card of ₹N is now generated. Due in K days yyyy-MM-dd"; extend due-date parsing to `MMMM d, yyyy`, `MMM d, yyyy`, `yyyy-MM-dd`, ordinal `d'th' MMMM, yyyy`, and return IST start of day; ignore SmartEMI "eligible for conversion to EMI". In `IndianBankTransactionPatterns.kt` add: Slice repayment email, HDFC "Online Payment of Rs.N vide Ref# R was credited to your card ending NNNN" (keep ref), PayZapp "Your payment of Rs.N to … BILLPAY" (BILL_PAYMENT debit). Use the SMS DLT header / Gmail sender title as the first bank signal and let it override a pattern's hard-coded bankCode on disagreement; word-boundary matching in `detectBankCode`. In `RoomTransactionInboxRepository.persistParsedResult`, when a statement or repayment has no digits, resolve the bank's single active CREDIT_CARD; skip inserting a statement if one exists for the same account, due date and total. Ignore `com.android.shell` in release builds. Synthetic fixtures only; unit tests in `RegexTransactionParserTest.kt` and repository tests. Update `supported_transaction_patterns.md` and `transaction_parser.md`. Do not touch dedupe or the schema.

**H2 (Opus 5.5 · medium · plan-then-build)**
> Plan first, then build after approval. Redesign card repayment linking and billing cycles. (1) Room v15→v16: add `statement_payments(statementId, transactionId, amountMinor)`; `card_statements.periodStartEpochMs/periodEndEpochMs/sourceKind` + dedupe key; `accounts.statementDay/dueDay/graceDays/cycleSource`. (2) Replace `linkPaymentIfTransfer`'s "earliest open statement + increment + cap" with: allocate to the latest open statement whose statement date ≤ payment date; on statement insert, retroactively allocate repayments since the statement date; carry excess as card credit; derive `paidMinor`/status from links (idempotent with undo/mark-paid). (3) Learn cycle days from ≥2 statements; editable. (4) Utilization = last statement outstanding − payments since + net unbilled since statement date; show the basis. (5) PDF import upserts a statement row from its period. Tests replaying: payment before statement; 9 reposts of one statement; payment larger than an old small bill. Keep ledger-invariants, migration tests, sync GET for statements.

**J (Opus 5.5 · medium · plan-then-build)**
> Plan first. Add transaction metadata storage per section D: `captured_alerts` channelKind/senderId/subText/isGroupSummary/extrasJson/matchedPatternId; `transaction_facts`; `counterparties` + `counterparty_identifiers`; `transactions.counterpartyId`. Extend `ParsedTransaction` with the extracted identifiers (VPA, account mask, IFSC, UTR/RRN/bank ref/order id, gateway descriptor, raw payee) and the listener to capture the extra notification fields. Auto-fill merchant/category from identifiers at capture; learn aliases on user edit; never override USER fields; OWN_ACCOUNT counterparties propose TRANSFER. Backfill from `captured_alerts.normalizedText`. CSV: new columns masked by default plus `card_statements.csv`. Local-only; synthetic fixtures; migration tests.

## Still uncertain (addendum)
- `card_statements` isn't exported, so "zero statements" is inferred from three things: the 14 bill alerts are unmatched (`hasParsedTransaction = 0`), the regex port matches 0 rows, and there is no other insert path (`grep CardStatementEntity(` gives one call site). High confidence, but a phone check of Accounts → card → Statements would settle it.
- Whether Harsh has set credit limits, i.e. whether utilization is shown at all.
- Which alert produced the ₹8,642 HDFC credit row (SMS, created Nov 25 10:01 IST). The HDFC "credited to your card" SMS is a different, unmatched alert from Nov 26.
- Which account paid the Slice repayments; no debit alerts for them appear. Also why SBI ••2684 shows no debits at all (alerts off, or spending only via Slice UPI).
- The ₹999 "slice" merchant row and the ₹11,000 "club facility" row: raw text isn't exported.
- I didn't verify any of this on the device or emulator.
