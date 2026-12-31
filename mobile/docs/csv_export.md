# CSV Ledger Export and Import

## Purpose

CSV export is the user-directed portability path for the Room ledger while automatic Android backup stays off. It lets you save reviewed transactions to a file you choose. CSV import reads that same Ftracker ledger file back and merges missing rows. It is not encrypted backup and it is not sync.

Use this when:

- the app may be uninstalled and you need a recoverable ledger snapshot;
- you want a spreadsheet-readable dump for local auditing;
- you need unmatched finance-like alerts as fixtures for new parser patterns.

## Runtime Flow

```text
Inbox overflow → Export CSV   (also Settings → Export as CSV, and the web Settings screen)
        |
        v
Plaintext confirmation dialog
        |
        v
Android SAF CreateDocument (text/csv)
        |
        v
NotificationsViewModel.exportCsv
        |
        v
TransactionInboxRepository.exportLedgerCsv
        |
        +--> listReviewedTransactionsForExport
        +--> listUnmatchedAlertsForExport (optional)
        |
        v
CsvLedgerExporter.writeLedger -> user-selected Uri
```

Import:

```text
Inbox overflow → Import CSV   (also Settings → Import a CSV, first-run restore, and the web Settings screen)
        |
        v
Merge confirmation dialog
        |
        v
Android SAF OpenDocument (text/csv)
        |
        v
NotificationsViewModel.importCsv
        |
        v
CsvLedgerParser.parse (fail closed)
        |
        v
TransactionInboxRepository.importLedgerCsv
        |
        +--> skip existing transaction / alert ids
        +--> insert missing alerts, stub accounts, transactions
        +--> relink card repayments
```

## Important Files

- `app/src/main/java/com/ftracker/mobile/feature/transactions/data/export/CsvLedgerExporter.kt` writes RFC-style CSV with formula-injection hardening.
- `app/src/main/java/com/ftracker/mobile/feature/transactions/data/export/CsvLedgerParser.kt` reads that same header and rejects any other CSV.
- `app/src/main/java/com/ftracker/mobile/feature/transactions/data/export/CsvLedgerFormat.kt` holds the shared ledger header.
- `app/src/main/java/com/ftracker/mobile/feature/transactions/data/local/TransactionExportRow.kt` holds export projections.
- `app/src/main/java/com/ftracker/mobile/feature/transactions/data/local/TransactionInboxDao.kt` owns the read-only export queries.
- `app/src/main/java/com/ftracker/mobile/feature/transactions/data/RoomTransactionInboxRepository.kt` loads rows and calls the exporter.
- `app/src/main/java/com/ftracker/mobile/feature/notifications/presentation/NotificationsFragment.kt` owns confirmation, SAF picker, and toast feedback.
- `app/src/test/java/com/ftracker/mobile/feature/transactions/data/export/CsvLedgerExporterTest.kt` covers quoting and formula neutralization.
- `app/src/test/java/com/ftracker/mobile/feature/transactions/data/export/CsvLedgerParserTest.kt` covers round-trip parse, formula-prefix strip, and header rejection.
- `app/src/androidTest/java/com/ftracker/mobile/feature/transactions/data/TransactionInboxDaoTest.kt` covers approved-only and unmatched optional filtering, plus merge restore and a bad-header import that leaves Room unchanged.

## What Is Exported

Default export includes only:

- `transactions` where `deletedAtEpochMs IS NULL`
- and `isReviewed = 1`

Default export excludes:

- pending review candidates
- rejected / soft-deleted transactions
- unmatched finance-like alerts

Optional checkbox **Include unsupported raw alerts** also exports `captured_alerts` where `hasParsedTransaction = 0`, excluding noise rows marked with parser version `300`. Those rows contain NFKC-normalized bank text and are more sensitive.

Other dialog options:

- **Include transactions still waiting for review** adds pending (not yet approved) rows; `is_reviewed` is `false` on them. Rejected / soft-deleted rows are never exported.
- **Masked / Full** is always asked and **Masked** is preselected. Masked masks third-party VPAs/phones/account masks and `raw_alert_text`; Full writes identifiers exactly as stored. The choice is not remembered and Cancel writes no file.
- **Also save card statements (second file)** opens a second save picker after the ledger for `ftracker-card-statements-YYYY-MM-DD.csv`.

If the device has no system file picker, the app shows a message instead of crashing.

## Column Contract

Every row uses the same header. `record_kind` is either `transaction` or `unmatched_alert`.

| Column | Transaction rows | Unmatched alert rows |
| --- | --- | --- |
| `record_kind` | `transaction` | `unmatched_alert` |
| `id` | transaction UUID | alert UUID |
| `source_alert_id` | source alert UUID | same as alert UUID |
| `notification_key` | Android notification key | Android notification key |
| `source_package` | posting package | posting package |
| `occurred_at_epoch_ms` / `occurred_at_utc` | transaction time | alert posted time |
| `type` | `DEBIT` / `CREDIT` | empty |
| `amount` / `amount_minor` | major and paise amounts | empty |
| `currency_code` | e.g. `INR` | empty |
| `channel` | e.g. `UPI` | empty |
| `instrument_type` / `instrument_last_digits` | instrument fields | empty |
| `merchant_or_title` | merchant name | alert title |
| `reference` | UPI/reference when present | empty |
| `available_balance` / `available_balance_minor` | when present | empty |
| `source_bank_code` | bank code when known | empty |
| `confidence` | parser confidence | empty |
| `is_reviewed` | `true` | `false` |
| `possible_duplicate_of_id` | advisory duplicate id | empty |
| `created_at_*` / `updated_at_*` | transaction timestamps | first/last seen timestamps |
| `parser_version` | parser version of the source alert | retained parser version |
| `raw_alert_text` | source alert text (masked by default) | normalized unmatched alert text (masked by default) |
| `account_id` / `account_name` | linked account when present | empty |
| `transfer_counterparty_account_id` | transfer destination when type is TRANSFER | empty |
| `category_id` | ledger category id when set | empty |
| `note` | user note | empty |
| `tags` | tags joined with `;` (e.g. `refund;one_off`) | empty |
| `is_time_unknown` | `true` when the alert had a date but no time | empty |

`is_reviewed` is `true` except for pending rows exported with the option above.

### `card_statements.csv`

One row per non-deleted card statement, ordered by due date: `id`, `account_id`, `account_name`, `statement_date_ist`, `due_date_ist` (IST calendar days, `yyyy-MM-dd`), `total_due` / `total_due_minor`, `minimum_due` / `minimum_due_minor`, `paid` / `paid_minor`, `status`, `source_alert_id`, `created_at_*`, `updated_at_*`.

Amounts are written as both major units (`amount`, two decimals) and minor units (`amount_minor`, paise) so spreadsheet users and importers do not need to guess scale.

## Safety Rules

- Export is explicit and user-initiated. There is no silent background dump.
- Destination uses Storage Access Framework (`ACTION_CREATE_DOCUMENT`). No broad storage permission.
- The app does not write a temporary plaintext CSV into app-private cache before handing it off.
- UI copy states that CSV is plain text and should be saved only to a private location.
- Each cell is double-quoted. Internal quotes are doubled (`"` -> `""`).
- CR / LF / NUL in cell text are replaced with spaces so one logical record stays one CSV line.
- Cells whose first non-whitespace character looks like a spreadsheet formula (`=`, `+`, `-`, `@`, tab, BOM, and common full-width variants) are prefixed with `'` before quoting. This follows OWASP CSV-injection guidance for spreadsheet viewers.
- Encryption is intentionally out of scope for this slice. Encrypted backup is a separate future feature.

## How To Export On Device

1. Install the debug app and open the transaction inbox (card or compact view).
2. Capture and **Approve** at least one parsed transaction.
3. Open the overflow menu and tap **Export CSV**.
4. Leave **Include unsupported raw alerts** unchecked for a ledger-only dump, or check it when you need parser fixtures. The body switches to the stronger warning when checked.
5. Tap **Export** or **Cancel**. The dialog no longer stacks two export actions around Cancel.
6. Choose a private destination in the system file picker. Suggested name uses the Asia/Kolkata calendar date: `ftracker-ledger-YYYY-MM-DD.csv`.
7. Confirm the toast row count, then open the file in a local spreadsheet or text editor.

## Validation

Run from the `mobile/` directory:

```shell
./gradlew :app:testDebugUnitTest --tests 'com.ftracker.mobile.feature.transactions.data.export.*'
./gradlew :app:connectedDebugAndroidTest --tests 'com.ftracker.mobile.feature.transactions.data.TransactionInboxDaoTest'
./gradlew :app:assembleDebug
```

Manual checks:

1. Approved-only export contains reviewed transactions and omits pending / rejected rows.
2. Optional unmatched export adds `unmatched_alert` rows with `raw_alert_text`.
3. A merchant or raw alert starting with `=` / `+` / `-` / `@` appears quoted with a leading `'` in the CSV.
4. Failed export shows an error toast and leaves Room data unchanged.
5. Import of a Full ledger export into an empty ledger restores the reviewed rows; importing the same file again skips those ids.
6. A non-Ftracker CSV shows an error toast and leaves Room data unchanged.

## Import

Inbox overflow **Import CSV**, Settings **Import a CSV**, first-run restore, and the web Settings screen accept only a Ftracker ledger export with the current header. The confirm dialog states that import merges, skips ids already on the phone, and never wipes the ledger. A Full export restores identifiers as stored. A Masked export is accepted too (the importer does not check the Masked/Full choice) and restores amounts, merchants, categories, and notes; account digits, raw text and VPAs stay masked.

Merge rules:

- Parse the whole file first. A bad header or row aborts with Room unchanged.
- Store `amount_minor` as `Long` paise.
- Keep CSV ids, review state, category, note, tags, and timestamps so a re-import is idempotent.
- Recreate a missing source alert. Title comes from `merchant_or_title`; body from `raw_alert_text`.
- If `account_id` is missing locally, attach to a live account with the same bank, last digits, and kind, or insert a stub. Credit-card stubs stay unapproved until a limit is saved.
- Card statements, budgets, merchant rules, counterparties, and rewards are not in the ledger CSV and are not restored.

## How To Import On Device

1. Export a ledger CSV from Inbox overflow or Settings → Export as CSV. Prefer **Full** when the file is the restore copy.
2. Open Inbox overflow or Settings and tap **Import CSV** (Settings: **Import a CSV**).
3. Read the merge warning, then pick the `ftracker-ledger-YYYY-MM-DD.csv` file.
4. Confirm the toast added / skipped counts. Home totals include newly inserted reviewed spends.

## Current Limitations

- CSV is plaintext portability, not encrypted backup.
- Pending review candidates are exported only when you tick the option.
- Soft-deleted rejected transactions are never exported.
- Import restores the ledger CSV only. `card_statements.csv` is not imported.
- Import does not restore budgets, merchant rules, counterparties, rewards, or `transaction_facts`.
- Opening the file in cloud-synced folders (Drive, Dropbox, etc.) is the user's choice and risk; the app cannot make that safe.

Exported transaction rows include `account_id`, `account_name`, and `transfer_counterparty_account_id` when present.

## Future Work

- Add passphrase-protected encrypted backup / restore before Ktor sync.
- Add optional date-range filters once the ledger is large enough to need them.
- Import `card_statements.csv` and the other Room tables that the ledger CSV omits.
