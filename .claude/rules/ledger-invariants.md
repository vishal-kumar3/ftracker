---
paths:
  - "mobile/**/*.kt"
  - "web/src/lib/**/*.ts"
---

# Ledger invariants

- One ledger, on the phone, is the source of truth.
- Phone and web totals must match `web/src/lib/analytics/spendParity.fixture.json`. When a rule changes, update both the Kotlin and Vitest tests.
- Every Room schema change needs a `Migration`, an exported schema JSON, `FtrackerDatabaseMigrationTest`, and the version bumped in `AGENTS.md` and `mobile/AGENTS.md`.
- Duplicates (`PossibleDuplicateMatcher`, `RoomTransactionInboxRepository`): ±3 IST days only when an explicit reference (UPI Ref / UTR / Ref No, 6+ chars, not x-masked) matches with the same type and amount; otherwise same account (or the same source bank when either row has no account), type and amount within 2 minutes (same IST day if time unknown) plus a similar merchant. Flag only, never auto-merge.
- Spend (`PeriodSpend`): reviewed DEBIT minus reviewed CREDIT tagged `refund`/`cashback`. Exclude TRANSFER-type rows, `repayment`/`bill_payment` tags, unreviewed rows, and flagged possible duplicates. Untagged credits do not reduce spend. Debits with category `transfer` count as spend on the phone (`PeriodSpend`) and the web (`aggregates.ts`); only budget caps exclude them.
