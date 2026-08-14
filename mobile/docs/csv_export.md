# CSV Ledger Export

## Purpose

CSV export is the user-directed portability path for the Room ledger while automatic Android backup stays off. It lets you save reviewed transactions to a file you choose. It is not encrypted backup and it is not sync.

Use this when:

- the app may be uninstalled and you need a recoverable ledger snapshot;
- you want a spreadsheet-readable dump for local auditing;
- you need unmatched finance-like alerts as fixtures for new parser patterns.

## Runtime Flow

```text
Inbox overflow → Export CSV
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

## Important Files

- `app/src/main/java/com/ftracker/mobile/feature/transactions/data/export/CsvLedgerExporter.kt` writes RFC-style CSV with formula-injection hardening.
- `app/src/main/java/com/ftracker/mobile/feature/transactions/data/local/TransactionExportRow.kt` holds export projections.
- `app/src/main/java/com/ftracker/mobile/feature/transactions/data/local/TransactionInboxDao.kt` owns the read-only export queries.
- `app/src/main/java/com/ftracker/mobile/feature/transactions/data/RoomTransactionInboxRepository.kt` loads rows and calls the exporter.
- `app/src/main/java/com/ftracker/mobile/feature/notifications/presentation/NotificationsFragment.kt` owns confirmation, SAF picker, and snackbar feedback.
- `app/src/test/java/com/ftracker/mobile/feature/transactions/data/export/CsvLedgerExporterTest.kt` covers quoting and formula neutralization.
- `app/src/androidTest/java/com/ftracker/mobile/feature/transactions/data/TransactionInboxDaoTest.kt` covers approved-only and unmatched optional filtering.

## What Is Exported

Default export includes only:

- `transactions` where `deletedAtEpochMs IS NULL`
- and `isReviewed = 1`

Default export excludes:

- pending review candidates
- rejected / soft-deleted transactions
- unmatched finance-like alerts

Optional checkbox **Include unsupported raw alerts** also exports `captured_alerts` where `hasParsedTransaction = 0`. Those rows contain NFKC-normalized bank text and are more sensitive.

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
| `parser_version` | empty | retained parser version |
| `raw_alert_text` | empty | normalized unmatched alert text |
| `account_id` / `account_name` | linked account when present | empty |
| `transfer_counterparty_account_id` | transfer destination when type is TRANSFER | empty |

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
7. Confirm the snackbar row count, then open the file in a local spreadsheet or text editor.

## Validation

Run from the `mobile/` directory:

```shell
./gradlew :app:testDebugUnitTest --tests 'com.ftracker.mobile.feature.transactions.data.export.CsvLedgerExporterTest'
./gradlew :app:connectedDebugAndroidTest --tests 'com.ftracker.mobile.feature.transactions.data.TransactionInboxDaoTest'
./gradlew :app:assembleDebug
```

Manual checks:

1. Approved-only export contains reviewed transactions and omits pending / rejected rows.
2. Optional unmatched export adds `unmatched_alert` rows with `raw_alert_text`.
3. A merchant or raw alert starting with `=` / `+` / `-` / `@` appears quoted with a leading `'` in the CSV.
4. Failed export shows an error snackbar and leaves Room data unchanged.

## Current Limitations

- CSV is plaintext portability, not encrypted backup or restore.
- Pending review candidates are never exported.
- Soft-deleted rejected transactions are never exported.
- Import / restore from CSV is not implemented.
- Opening the file in cloud-synced folders (Drive, Dropbox, etc.) is the user's choice and risk; the app cannot make that safe.

Exported transaction rows include `account_id`, `account_name`, and `transfer_counterparty_account_id` when present.

## Future Work

- Add passphrase-protected encrypted backup / restore before Ktor sync.
- Add optional date-range filters once the ledger is large enough to need them.
- Add CSV import only if restore-from-export becomes a real requirement.
