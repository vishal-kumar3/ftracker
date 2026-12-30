# Changelog

All notable Ftracker changes on the `develop` integration branch.

## Unreleased

### Redesign part 2

- Inbox shows a card for alerts it could not read, a chart when empty, and opens the bank message in a sheet.
- Home offers auto-approve after repeated spends and shows what you approved and removed today.
- Merchants are grouped, and each can opt out of auto-approve. Link UPI uses a sheet.
- Hand-recorded part payments now combine with detected repayments (Room v26).
- Fixed: adding a Wallet account crashed.

### Inbox

- P-U1: the review card shows the stored identifier in full (VPA, else UTR/reference, else counterparty account mask). Medium and Low parses show a confidence chip and a why line from stored `parseReasons`. High stays quiet.
- P-C3: tap an unlinked VPA to link it to a person or merchant, optionally applying the name to past rows.
- P-R4: unmatched Inbox rows can Teach a local sender-scoped template. Similar later alerts parse at confidence 0.60 and stay in Inbox. Templates are not uploaded.

### Counterparties

- P-C3: Settings → Counterparties lists people and merchants. Detail shows identifiers in full, this-month totals, and Merge / Split / Forget with undo.
- P-C4: a matched statement import line can add a STATEMENT VPA or phone to that row’s counterparty. Conflicts and misses do not merge or learn.

### Insights

- P2-I1: Home and web Overview can scope spend to two or more approved accounts. Combined and one-account stay as they were. Combined still includes cash and unapproved-account rows; Selected keeps only those accounts. Selected uses the calendar month (no mixed card cycles). The choice stays on the device.

### Docs

- Refreshed `docs/planning/pending.md` and living audits against `main` @ `5328b61` (#74). P0b slices through P-R4 are on `develop`. Remaining items are P2.
