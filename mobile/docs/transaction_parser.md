# Transaction Parser

## Purpose

The transaction parser turns raw Android notifications into structured financial transaction data. This slice only parses notifications already captured by `NotificationListenerService`; it does not read the SMS inbox directly and does not require `READ_SMS` or `RECEIVE_SMS`.

The parser is designed for bank and card alert formats that change over time. Bank-specific patterns live in one registry, generic fallback patterns run last, finance-like unmatched alerts are retained in Room so missed formats can be converted into new fixtures, and explicitly classified noise is retained without becoming an Inbox item.

## Runtime Flow

```text
Android notification
        |
        v
FtrackerNotificationListener
        |
        v
TransactionAlertInput
        |
        v
RegexTransactionParser.parseResult
        |
        +--> ignore unclassified non-finance alerts
        +--> retain classified noise outside Inbox
        |
        v
TransactionInboxRepository.capture
        |
        +--> captured_alerts (always for finance-like)
        +--> transactions (when a pattern matches)
        |
        v
Room Flow -> NotificationsViewModel -> Inbox (card review + compact list; see inbox.md)
```

`FtrackerNotificationListener` extracts the notification title and text, creates a `TransactionAlertInput`, and asks `RegexTransactionParser.parseResult` to classify it. Finance-like alerts and explicitly classified noise are persisted; unclassified non-finance alerts are ignored. Noise has `isNoise = true`, `noiseReason`, the legacy parser version marker, and a dismissal timestamp. It creates no transaction, is hidden from Inbox and is excluded from unmatched-alert CSV. OTP alert text is retained verbatim on-device. Matched finance alerts create a reviewable transaction candidate and `transaction_facts` containing the extracted identifiers. Capture metadata records the channel, sender, sub-text, bundle status, matched pattern and parse reasons when available. Exact callback duplicates are ignored by fingerprint; possible cross-source duplicates are bounded by amount/type/time when matching an explicit reference, or by amount, identified account, close time, and similar merchant, and are never auto-merged.

## Counterparties

Capture resolves a counterparty by VPA first and then normalized merchant name alias. A match fills a missing merchant name and category without overriding parser or user fields. Approving or editing a named reviewed row learns NAME_ALIAS and VPA identifiers under the counterparty, with the category from the user only. Auto-approved refunds and cashback do not teach the counterparty. Stored VPA values and name aliases stay in full on-device.

## Important Files

- `app/src/main/java/com/ftracker/mobile/core/transactions/ParsedTransaction.kt` contains the typed parser output.
- `app/src/main/java/com/ftracker/mobile/core/transactions/TransactionParseResult.kt` distinguishes ignored, classified noise, unmatched finance-like, and matched alerts.
- `app/src/main/java/com/ftracker/mobile/core/transactions/TransactionAlertInput.kt` is the framework-free input model.
- `app/src/main/java/com/ftracker/mobile/core/transactions/BankTransactionPattern.kt` defines one regex parsing rule.
- `app/src/main/java/com/ftracker/mobile/core/transactions/IndianBankTransactionPatterns.kt` contains bank-specific patterns and generic fallbacks.
- `app/src/main/java/com/ftracker/mobile/core/transactions/RegexTransactionParser.kt` contains normalization, filtering, matching, extraction, and confidence scoring.
- `app/src/main/java/com/ftracker/mobile/core/notifications/FtrackerNotificationListener.kt` wires parsing into durable capture.
- `app/src/main/java/com/ftracker/mobile/feature/transactions/data/RoomTransactionInboxRepository.kt` owns fingerprinting, atomic writes, and review mutations.
- Inbox review UX (card queue, compact list, category chips) is documented in [`inbox.md`](./inbox.md). `NotificationsFragment` / `NotificationsViewModel` own that screen; `NotificationsAdapter.kt` is the compact list.
- `app/src/test/java/com/ftracker/mobile/core/transactions/RegexTransactionParserTest.kt` is the regression test suite for supported formats.
- `app/src/androidTest/java/com/ftracker/mobile/feature/transactions/data/TransactionInboxDaoTest.kt` covers persistence, dedupe, and review.

## Parsed Data Model

Recent parser slices add:

- `CounterpartyNameExtractor` for labelled payer/payee forms, with gateway/legal cleanup reused by pattern parsing.
- `AlertKind.INFO` routing for refund initiated (`refund initiated`, `refund has been initiated`, `refund … initiated`, `rrn for refund`), payment failed, mandate request, SIP, gift-card and cancellation alerts; these are kept out of transaction/Inbox paths.
- `confidenceReasons` and `confidenceBand` metadata on parsed transactions: `HIGH >= 0.85`, `MEDIUM >= 0.65`, `LOW < 0.65`.
- Email footer trimming and an `isTruncated` flag for notification-limited text.
- Presentation-only Title Case formatting through `MerchantNames.formatDisplayName`; stored and rule keys remain unchanged.

`ParsedTransaction` currently captures:

- `sourceId`: notification key, used to trace the parsed record back to the source alert.
- `sourceBankCode`: bank code, such as `HDFC`, `AXIS`, or `SBI`. A trusted sender (an SMS sender id as the title, or any title from an SMS or email app) wins over a pattern's bank; then the pattern, the app package, and the body (word-bounded, payee-side names skipped). See [`supported_transaction_patterns.md`](./supported_transaction_patterns.md).
- `type`: `DEBIT` or `CREDIT`.
- `amountMinor`: amount in minor units. For INR this means paise, so `Rs.450.00` becomes `45000`.
- `currencyCode`: currently defaults to `INR`.
- `channel`: payment rail such as `UPI`, `IMPS`, `NEFT`, `RTGS`, `ATM`, `POS`, `CARD`, `ONLINE`, `WALLET`, or `UNKNOWN`.
- `instrument`: account/card/wallet type plus last visible digits when present.
  A vague "card" (no "credit card" / "debit card" in the text, e.g. `Bank Card XX1234`) is instrument `CARD`. It resolves only to the single saved account with matching digits or issuer alias across all banks and kinds, including a 3-vs-4 digit suffix match. Zero or multiple matches leave the transaction unassigned and create no account.
- `merchantName`: merchant or receiver text when the pattern can capture it.
- `reference`: UPI/reference token when present.
- `availableBalanceMinor`: balance in minor units when the alert includes it.
- `confidence`: a transparent score capped at `0.95`.
- `rawText`: NFKC-normalized source text used for parsing.
- `occurredAtEpochMs`: optional. Prefers a body date in `Asia/Kolkata`, supports 24-hour or `a.m./p.m.` times whether the time comes before or after the date, and converts noon/midnight correctly. A date-only alert dated the same IST day it was posted uses the post time (`isTimeUnknown=false`); an earlier date or invalid meridiem hour stays at IST midnight with `isTimeUnknown`. Otherwise capture uses notification `postTime`.

Amounts are stored as `Long` minor units to avoid floating point rounding errors.

Persisted Room rows add UUID primary keys, `updatedAtEpochMs`, soft-delete `deletedAtEpochMs`, `isReviewed`, and optional `possibleDuplicateOfId`.

## Persistence rules

- Unrelated notifications are discarded.
- Finance-like unmatched alerts are retained in `captured_alerts` without a transaction row.
- Matched alerts create a transaction candidate with `isReviewed = false`.
- On process start, `reparseUnmatchedAlerts` re-runs the current parser on visible unmatched rows: newly matching formats become transaction/statement candidates; rows that fail the gate are dismissed.
- On process start, `backfillCaptureMetadata` fills missing source metadata and transaction facts for Room 21 captures in bounded batches. The pass is idempotent and does not re-run pattern parsing.
- The fingerprint (`AlertFingerprint`) is package + notification key + title + text, so a re-post under the same key refreshes one alert. The same package, title and text under a different key posted within ±60 s (`TransactionInboxDao.findAlertRepost`) is also treated as the same alert, so Gmail posting one email twice stores it once; the same text minutes or days later is a new alert.
- Exact fingerprint duplicates only refresh `lastSeenAtEpochMs`, unless the stored row is unmatched and the new parse succeeded — then the transaction/statement is attached.
- A valid explicit reference (UPI Ref / UTR / Ref No) with matching type and amount within a ±3-day IST window, or a matching amount/type/account/merchant close in time (when either row has no account, the same source bank stands in for it; merchants match after stripping a known gateway prefix such as `RSP*` and a legal suffix such as `PRIVATE LIMITED`; a bank-only match on a date-only row needs a merchant on both rows), is flagged as a possible duplicate and still requires review.
- Approve/edit set `isReviewed = true`. Reject sets a tombstone and hides the row from the inbox. Card and compact: swipe right approves, swipe left rejects (or dismisses unmatched). See [`inbox.md`](./inbox.md).
- Android automatic backup is disabled for this sensitive local database.

## Parser Stages

### 1. Normalize Text

`RegexTransactionParser` joins notification title and body, collapses repeated whitespace, trims the result, then applies Unicode **NFKC** normalization (`java.text.Normalizer`).

NFKC maps compatibility lookalikes (for example Mathematical Sans-Serif letters used in some SBI Credit Card alerts: `𝗌𝗉𝖾𝗇𝗍` → `spent`) to ASCII before the gate and bank regexes run. Patterns are written against this normalized text. `ParsedTransaction.rawText` stores the NFKC-normalized string.

### 2. Check Transaction Signal

Before running the bank patterns, the parser requires:

- a nonzero INR amount signal like `₹120`, `Rs.450.00`, or `INR 2,000.50` and a strong transaction verb like `debited`, `credited`, `spent`, `paid`, `withdrawn`, `transferred`, `received`, or `deposited`;
- narrow trusted-bank exception: a trusted bank sender with an INR or common foreign-currency amount and a money word can remain an unmatched finance candidate when the usual English gate does not recognize it. This preserves supported Hindi money words and foreign-currency payment alerts in the Inbox without converting foreign amounts to INR paise or parsing them as transactions. OTPs and non-bank/chat alerts do not qualify;
- no hard promotional signal like `pre-approved`, `apply now`, `payment reminder`, `bill payment is due`, or `points worth`. A DLT `-P` sender header is always promotional. For other trusted bank senders, hard promo signals veto only when there is no account mask and no completed-payment verb; this allows a real debit with a cashback-offer footer. An EMI-conversion promo is classified as noise before this gate. Order confirmation with no account mask is noise unless the sender is a trusted bank. Words like `offer`, `sale`, or `discount` still pass when the body has a completed-payment verb (`debited`, `paid`, `spent`, …);
- no failed-payment wording like `has failed`.

Bare “statement” in Gmail/marketing copy is not enough. Credit-card bill SMS still match first via `parseStatement` when they include total due and a pay-by date.

Gmail bundle summaries are split into one alert input per `EXTRA_TEXT_LINES` line. Each split line is marked as a bundle line. A financial line runs through the same gate and pattern order; an unmatched bundle line is kept as `BUNDLE_LINE` noise and dismissed from Inbox. OTP and promotional reasons keep their existing classifications. This prevents work-mail and other non-financial subjects from becoming transaction candidates without dropping the underlying capture.

This prevents common false positives such as credit card offers that mention spending, brokerage e-statements, and failed repayment SMS.

### 3. Match First Pattern

`IndianBankTransactionPatterns.all` is ordered from specific to generic. The parser uses the first matching pattern:

1. HDFC UPI debit.
2. HDFC credit-card debit.
3. ICICI NEFT credit with Info payee and available balance.
4. Axis UPI/P2M debit with reference and merchant.
5. SBI Credit Card spent (`ending with` last digits; defaults to `CARD` unless the text explicitly says UPI).
6. Slice Credit Card spent (defaults to `CARD` unless the text explicitly says UPI).
7. Axis Credit Card spent (defaults to `CARD` unless the text explicitly says UPI).
8. SBI UPI debit.
9. ICICI debit (body must mention `icici`).
10. Kotak UPI debit (no available-balance required).
11. Generic debit without balance (`a/c|card` mask; skipped when `avl|available|bal` remains).
12. Generic debit with balance.
13. Generic credit with balance.

Specific bank patterns should stay above generic fallbacks. Generic fallbacks should remain last. SBI Credit Card spent must stay above Axis UPI debit: after NFKC, `spent … at MERCHANT` would otherwise match Axis and mis-label the bank.

### 4. Extract Fields

Each `BankTransactionPattern` declares named capture groups, for example:

- `amount`
- `merchant`
- `instrument`
- `reference`
- `balance`

The parser reads only the groups declared by the pattern. If the pattern does not capture an account or card mask, `RegexTransactionParser` runs a shared fallback extractor against the raw text. After a match, it also scrapes `on 15-APR` / `on 12-Jul` / `on 12-07-26` / `on Sep 18, 2023` from the body into `occurredAtEpochMs` (IST start of day when no time is present; year-less dates use the notification’s posted year). Alert `postedAtEpochMs` stays the notification clock. Merchant text, including VPAs and masked ICICI `Info:` text, is never promoted to a reference; references come only from explicit reference groups.

The shared instrument fallback matches:

- masks after `a/c`, `acct`, `account`, or `card`, with optional `no.` / `:` / `#` (for example `A/c XX1234`, `card **6402`). A period after `account` is not a mask;
- bare last digits after `ending with` (for example `ending with 6402`).

### 5. Resolve Derived Fields

The parser resolves channel and instrument type from either the matched pattern or text keywords. For example, if the pattern does not specify a channel but the raw text contains `upi`, the channel becomes `UPI`. Occurrence time extraction supports ISO `on yyyy-MM-dd:HH:mm:ss`, `Date:` labels, `on DATE at HH:mm[:ss]`, and iMobile's `at HH:mm a.m. on DATE` order.

### 6. Score Confidence

The confidence score starts from a base value and increases when the result has stronger evidence:

- bank-specific pattern matched;
- merchant was captured;
- account/card last digits were captured;
- reference was captured;
- balance was captured.

This score is not a security guarantee. It is a debugging and review signal for deciding which parser outputs are strong enough to trust later.

## Adding A New Bank Format

Follow this loop for every new bank, card, or wallet format:

1. Write a synthetic fixture in the real notification shape and add a failing test in `RegexTransactionParserTest.kt` or `EmailAlertParsingTest.kt`.
2. Add one `BankTransactionPattern` entry in `IndianBankTransactionPatterns.kt`.
3. Keep the new bank-specific pattern above generic fallbacks.
4. Add one synthetic line for the pattern to `app/src/test/resources/parser-corpus/*.jsonl`. `ParserCorpusTest` fails if a pattern id has no line. The line schema and rules are in [Regression corpus](./supported_transaction_patterns.md#regression-corpus). Never copy a real notification.
5. Run `./gradlew :app:testDebugUnitTest` and `./gradlew :app:lintDebug`.

Example test shape:

```kotlin
@Test
fun parseExampleBankDebit(): Unit {
    val input: TransactionAlertInput = createInput(
        title = "EXAMPLEBK",
        text = "INR 999.00 debited from A/c XX1234 at EXAMPLE STORE. Avl Bal INR 5,000.00"
    )
    val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
    assertEquals(TransactionType.DEBIT, actualTransaction.type)
    assertEquals(99900L, actualTransaction.amountMinor)
    assertEquals("1234", actualTransaction.instrument.lastDigits)
}
```

Example pattern shape:

```kotlin
BankTransactionPattern(
    id = "example-bank-debit",
    bankCode = "EXAMPLE",
    bodyPattern = Regex(
        """(?:rs\.?|inr)\s*$amount\s+(?:debited|spent|paid).*?(?:a/c|acct|account|card)\s*$instrument.*?(?:at|to|for)\s*$merchant(?:\.|,|;|$)""",
        options
    ),
    type = TransactionType.DEBIT,
    channel = TransactionChannel.UNKNOWN,
    merchantGroup = "merchant",
    instrumentGroup = "instrument",
    confidenceBonus = 0.16
)
```

## Current Limitations

- The parser only sees notifications that Android exposes to `NotificationListenerService`.
- It does not scan historical SMS messages.
- Notification capture is not a complete statement ledger; import reconciliation (M2) surfaces statement lines with no matching notification as `statement_only`.
- It is India/INR-focused for now.
- Merchant extraction is best-effort and depends on bank text shape.
- A missed parse is expected for unknown formats; add a fixture and pattern rather than hiding the raw finance-like alert.
- Some bank SMS bodies use Unicode Mathematical Sans-Serif (or similar) lookalikes. NFKC handles the common compatibility cases; if a new obfuscation form does not normalize to ASCII, add a fixture and extend normalization intentionally.
- Possible duplicates are advisory only; users must approve or reject them.
- Automatic Android backup is disabled. CSV export and ledger CSV import are implemented for reviewed ledger portability; see [`csv_export.md`](./csv_export.md). Encrypted backup is still pending.

## Validation

Run from the `mobile/` directory:

```shell
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest
./gradlew :app:assembleDebug
```

Current parser tests cover:

- HDFC UPI debit.
- Axis UPI debit.
- SBI UPI debit.
- SBI Credit Card spent (ASCII and Mathematical Sans-Serif lookalike body).
- Generic credit with balance.
- Promotional credit card offer rejection.
- Non-finance notification rejection.
- Finance-like unmatched retention.

Manual validation:

1. Install **Ftracker Dev** (`./gradlew :app:installDebug` → `com.ftracker.mobile.debug`).
2. Enable notification access for Ftracker Dev (disallow daily Ftracker listener if you do not want dual capture).
3. Trigger or receive bank/card notifications (or ADB-post fixtures).
4. Check the transaction inbox in Ftracker Dev (card queue for parsed items; compact view for unmatched).
5. Parsed alerts should show type, amount, channel, merchant or account details, and Approve / Discard (or compact row actions).
6. Unmatched finance-like alerts appear in compact view as **Unsupported** (`Unsupported format — raw alert retained`). **Teach** can save a local sender-scoped template so a later similar alert parses. Built-in patterns still win first. Templates are not uploaded. Teach splits words on whitespace, and also splits UPI-style strings (two or more `/`), `WORD-WORD` pairs and `Ref:123` labels; `A/c`, dates, times and sender headers stay whole. An alert with only a foreign-currency amount cannot be taught, so it is never recorded as rupees.
7. Restart the app and confirm rows survive process death.

The listener reads the richest notification body available (`EXTRA_BIG_TEXT` / text lines / MessagingStyle / `EXTRA_TEXT`) so long BHIM-style alerts are not parsed from the collapsed one-liner only.

### ADB smoke on a physical device

Supported regex IDs, one example body each, verified `adb shell cmd notification post` commands, and moto g96 results live in [`supported_transaction_patterns.md`](./supported_transaction_patterns.md).

Device post format:

```shell
adb shell "cmd notification post -t \"HDFCBK\" hdfc_upi \"Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Avl Bal: Rs. 23,450.00\""
```

### CSV export smoke

Full export contract and safety rules: [`csv_export.md`](./csv_export.md).

1. Approve at least one parsed transaction.
2. Open the inbox overflow menu and tap **Export CSV**.
3. Confirm the plaintext warning and choose a private destination in the Android file picker.
4. Open the CSV and confirm it contains approved, non-deleted rows only.
5. Repeat with **Include unsupported raw alerts** enabled and confirm unmatched finance-like alerts appear as `unmatched_alert` rows.

## Statement alert shapes

`parseStatement` runs **before** transaction patterns. Supported body shapes (first regex wins):

1. Bill app: `smart statement for your <Bank> XXXX-NNNN … Bill amount: ₹<total> … Due date: <date>` (card digits optional)
2. UPI app: `Credit Card bill from <Issuer> Credit Card of ₹<total> is now generated. Due in N days <yyyy-MM-dd>` (no digits)
3. `statement … card … for|of Rs|INR <total> … due date|payment due … <date>`
4. `card|SBI card … total (amount) due … Rs|INR <total> … pay by|due date … <date>`
5. `total (amount) due … Rs|INR <total> … pay by|due date … <date>` (digits from body/title fallback)
6. `card … bill of|amount payable|outstanding … Rs|INR <total> … pay by|due date … <date>`

Minimum due is scraped separately via `min… due` **or** `MAD`. Dates parse case-insensitively: `d MMM yyyy`, `d MMM, yyyy`, `d MMMM yyyy`, `dd-MMM-yy`, `MMMM d, yyyy`, `MMM d, yyyy`, ordinals (`22nd November, 2026`), `yyyy-MM-dd`, `dd/MM/yyyy`, and similar. Due and statement dates are stored at **IST start of day** (rows saved before this were UTC midnight, the same IST day).

- **Statement date**: a printed `statement date <date>` / `generated on <date>` wins; otherwise text saying the bill `is` / `has been` / `was` (`now`) `generated` uses the IST day the alert was posted. It is kept only when it is on or before the due date and at most 62 days before it; otherwise `null`. `AccountStatementDay` learns the card's cycle day from it.
- **EMI offers**: "… is eligible for conversion to EMI" never creates a statement.
- **No card digits**: capture links the bill to the issuer's only active (not archived) credit card (`AccountMatcher.findSingleCreditCard`); with none or two or more, the bill is dropped.
- **Reposts**: if the card already has a statement (including a deleted one) with the same total due on the same IST due day, the alert is dismissed and no second row is written.

## Refunds, cashback, repayment, bill payment

Capture treats inbound money as `CREDIT`. `MoneyInSignals.classify` assigns a kind so those alerts skip Inbox (auto-approve) unless they are a possible duplicate. Cashback and repayment with no identified account stay in Inbox. A repayment CREDIT on a credit card with no digits first tries the issuer's only active credit card (`AccountMatcher.findSingleCreditCard`).

1. **Parse** — `generic-refund` / `generic-refund-of`, `generic-cashback` / `generic-cashback-of` (`cashback of Rs.N`, digits optional), `slice-credit-card-repayment`, `card-issuer-repayment-received`, `credit-card-online-payment-credited`, `bill-app-card-payment-successful`, `credit-card-payment-received`, `generic-bill-payment`, and `cc-billpay-debit` (bank-app `CC BILLPAY` → `bill_payment` DEBIT). `slice-savings-transfer` is a `TRANSFER` into Slice savings. Strong verbs include `refunded`, `cashback`, `repayment`, and `bill payment`. `MoneyInSignals` also reads `credit card payment was successful` as repayment and `CC BILLPAY` as bill payment.
1b. **One payment, one repayment** — issuer email, bank SMS and bill-app confirmation of the same payment: when a repayment already exists on that card with the same amount on the same IST day (`countRepaymentsForCard`), the later alert is dismissed as evidence, never a second credit.
2. **Tag + category** — `refund` / `cashback` / `repayment` / `bill_payment` tags; categories `refund`, `cashback`, `repayment`, or existing `bills`.
3. **Net spend** — `PeriodSpend` (and dashboard `monthlyBurn`) sums **reviewed** DEBIT except `repayment`/`bill_payment` tags, then subtracts reviewed CREDIT tagged `refund` or `cashback`. Unreviewed Inbox rows and rows with `possibleDuplicateOfId` are excluded. Untagged credits (salary, UPI receive) do not reduce spend.
4. **Usage** — card CREDIT already nets in `AccountMetrics`. Reviewed repayment / bill-payment CREDITs on a credit card (and TRANSFERs into it) pay its statements through `statement_payments`; see **Statement payments** below. Merchant refunds do **not**.
5. **Statements** — `parseStatement` inserts `card_statements` and dismisses the source alert (not an Inbox card).

Device fixtures: `generic-refund`, `generic-cashback`, `generic-money-in` in [`supported_transaction_patterns.md`](./supported_transaction_patterns.md); post via [`post_test_notifications.sh`](./post_test_notifications.sh).

- M1 capture reliability (BHIM / Slice / SBI credit corpus) closed 2026-07-21 — device checklist in [`supported_transaction_patterns.md`](./supported_transaction_patterns.md).
- **M2 reconciliation** — `POST /api/v1/imports/statements` matches statement line items to notification captures via `StatementLineMatcher` (UPI `reference` or unique IST-day amount on the import account). Unmatched lines insert as reviewed rows tagged `statement_only`; the Import page shows matched / missed / already-imported counts. See [`local_sync.md`](./local_sync.md).

## Future Work

- Add explicit encrypted backup before Ktor sync. CSV export details live in [`csv_export.md`](./csv_export.md).
- Add direct SMS import only if notification capture misses too many formats and the permission tradeoff is acceptable.
- Broader statement bank formats (M3).
- Add pending/reversal lifecycle linking (link refund CREDIT back to original DEBIT).
- Live issuer rewards balances (statement points SMS or manual balance entry).
- Richer money-in UI: distinct refund vs income chips on Inbox / Ledger.
- Reverse reconciliation: notification rows in period with no statement line.

## Accounts and statements

- Capture matches bank and instrument kind, preferring exact digits over a unique three/four-digit suffix. A four-digit alert can refine a three-digit account. A short suffix shared by multiple compatible accounts stays unassigned. Without digits, only a known issuer and explicit kind with one active match identify an account; ambiguity never creates an unnamed account.
- For IMPS, NEFT or UPI, opposite alerts on two different approved, active bank/debit accounts can identify one own-account transfer. The rail, explicit unmasked reference, currency, amount and ±3-day IST window must agree. Capture keeps the first row and its review state; its `accountId` is the debit side and `transferCounterpartyAccountId` the credit side. The other alert is retained as evidence, not income or a spend. Same-side duplicates still follow the ordinary review path.
- Without a shared reference, capture only proposes (`transferCounterpartyAccountId` on the unreviewed debit): a `to [Bank] A/c NNNN` mask matching an own account, a unique opposite leg with the same amount and payee name (see `OwnTransferProposal.findPeer`), or a learned payee (`OWN_PAYEE` / VPA identifier on the `OWN_ACCOUNT` counterparty).
- In **Accounts → Approve** on an unapproved credit card, **Merge card** appears when an approved card from another issuer has the same digits. Choose the correct card, then confirm. Its settings stay unchanged; transactions, statements, summaries and reward entries move together. Later alerts under the old identity use the retained card. If both cards have an imported summary ending on the same date, the dialog reports the period and nothing moves.
- Credit-card statement notifications create `card_statements` with total due, min due, and due date.
- `TRANSFER` transactions into a card (`transferCounterpartyAccountId`, else `accountId`) count as repayments.
- Manual mark-paid (and undo) updates `paidMinor` + `status` locally and over sync via `PUT /api/v1/statements/{id}/payment`.

### Statement payments (Room v19)

`StatementPaymentLinker.reallocateCard` rebuilds a card's `statement_payments` from scratch whenever a repayment or a statement on it changes (approve, edit, unapprove, reject / unreject, Sync tag edit or delete, manual create, statement capture, reopen). `StatementPaymentAllocation` replays the card's reviewed, non-duplicate repayments oldest first: each pays the **latest** statement whose statement date (else capture time) is on or before the payment and still has something outstanding, up to that outstanding amount. Excess stays unlinked as card credit (the next bill nets it). A statement whose stored `paidMinor` equals its linked sum gets `paidMinor` = linked sum and status PAID / OVERDUE (past due) / PARTIAL / OPEN. One whose `paidMinor` differs was set by the user (mark paid, reopen, a dashboard edit, or a pre-v19 value; the migration does no backfill): it still takes its share of repayments, but its paid amount and status are kept. Reopen after a hand mark-paid falls back to the linked sum; reopen on a statement that repayments paid sets 0 as a user override.

**Part payments (v26).** An amount recorded by hand is a `statement_hand_payments` row, not an override: `paidMinor` = linked repayments + the part of hand records no repayment covers, capped at the total due. A repayment within ₹1 of a record, dated from 7 days before to 3 days after it and not already linked when it was recorded, is the same money and counts once (one repayment per record). Mark fully paid creates no record. Undo deletes the record; reopen (or a web edit below the hand total) deletes the statement's records. Hand records stay on the phone (no Sync, CSV export or import).
- Due timeline groups statements as Overdue / Due soon (7 days) / Later / Paid on mobile Accounts and web Cards.
- Utilization uses statement outstanding ÷ `creditLimitMinor`. Estimated rewards use `rewardBaseBps` × debit spend.

## Capture facts (P-C2b)

`transaction_facts` is written at capture and backfilled at startup from `captured_alerts.normalizedText` (idempotent, keyset-paged). Own accounts are seeded as `OWN_ACCOUNT` counterparties. `CounterpartyLearner` can merge (with undo), split (with undo), and forget identifiers. Settings → Counterparties lists people and merchants; detail shows identifiers in full, this-month paid/received, and Merge / Split / Forget. Inbox tap on an unlinked VPA opens **Who is {VPA}?** and can apply the linked name to past rows. A matched statement import line can add STATEMENT-sourced VPA or phone identifiers to that row’s counterparty. Merchant rules may target a `counterpartyId`. Room is v26; `user_alert_templates` stores teach-the-parser rules. The dashboard lists counterparties read-only at `#/counterparties`.
