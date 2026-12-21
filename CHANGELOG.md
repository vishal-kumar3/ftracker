# Changelog

All notable Ftracker changes on the `develop` integration branch.

## Unreleased

### Inbox

- P-U1: the review card shows the stored identifier in full (VPA, else UTR/reference, else counterparty account mask). Medium and Low parses show a confidence chip and a why line from stored `parseReasons`. High stays quiet.
- P-C3: tap an unlinked VPA to link it to a person or merchant, optionally applying the name to past rows.

### Counterparties

- P-C3: Settings → Counterparties lists people and merchants. Detail shows identifiers in full, this-month totals, and Merge / Split / Forget with undo.
- P-C4: a matched statement import line can add a STATEMENT VPA or phone to that row’s counterparty. Conflicts and misses do not merge or learn.

### Docs

- Refreshed `docs/planning/pending.md` and living audits against `main` @ `5328b61` (#74). Next ordered slice is P-R4.
