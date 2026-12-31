# Local Sync Mode

Phase 2 turns the phone into a temporary local host so a laptop (or the same phone’s browser) can pull and update the reviewed ledger. Phase 3 serves the Svelte dashboard from the same origin and allows Vite on `localhost:5173` via CORS.

## Status

Implemented:

- Explicit Sync Mode start/stop from Settings
- Foreground service with ongoing notification and Stop action
- Ktor CIO server bound to `0.0.0.0` on port `8080` (display URL prefers LAN / hotspot, else `127.0.0.1`)
- Temporary 4-digit PIN with bearer auth and lockout
- DNS-SD advertisement (`Ftracker` / `_http._tcp.`) with IP URL fallback
- Reviewed Room ledger reads, including soft-deleted rows
- LWW category updates and soft deletes
- CORS for Vite origins (`http://localhost:5173`, `http://127.0.0.1:5173`)
- Same-origin SPA from packaged `web/dist` at `/` when the dashboard build is present
- Statement import (`POST /api/v1/imports/statements`) from the dashboard Import page for SBI savings, HDFC credit card, and slice credit card
- Category budgets, merchant rules, and the category catalog (`GET`/`PUT /api/v1/budgets`, `GET`/`PUT /api/v1/rules`, `GET`/`PUT /api/v1/categories`). Phone Room wins when Sync is connected; browser `localStorage` is a cache for budgets/rules.
- Counterparty read API and dashboard view (`GET /api/v1/counterparties`). Identifiers are shown in full in the dashboard; web exports, if added later, use the same Masked/Full choice.

Not in this phase:

- Encrypted backup
- Other banks / OCR of scanned statement PDFs
- TLS / HTTPS

## Dashboard

1. Open **Settings** and tap **Start Sync Mode**.
2. On this phone, tap **Open dashboard** (packaged SPA at the session URL). Or tap **Copy PIN** / **Copy URL** for a laptop.
3. Open the dashboard in one of two ways:
   - **Same-origin:** **Open dashboard**, or browse to the displayed URL (LAN/hotspot IP, or `http://127.0.0.1:8080/` on this phone). Requires a prior `npm run build` in `web/` so assets are copied into the APK.
   - **Vite dev:** `cd web && npm run dev`, open `http://localhost:5173`, enter the phone URL + PIN (CORS allows this origin).
4. Browsers generally cannot resolve mDNS. Always use the displayed IP URL, not a `.local` hostname.
5. Tap **Stop Sync** when finished (the button is hidden while Sync is off).

“Pending review” in the dashboard means reviewed rows with `categoryId == null`, not the phone notification inbox.

## Lifecycle

1. Open **Settings**.
2. Tap **Start Sync Mode** (allowed anytime — Wi‑Fi, hotspot, or offline).
3. Grant notification permission if prompted (Android 13+). Denial does not block Sync Mode; the drawer stop control may be hidden.
4. Copy the displayed URL and PIN (LAN/hotspot IP when available, otherwise `http://127.0.0.1:8080`).
5. Use curl or the dashboard against that URL (same-device browser works via loopback).
6. Tap **Stop Sync** (or the notification action) when finished.

Sync Mode does not start on boot or app launch. Losing Wi‑Fi does not stop the session.

## API

Base URL example: `http://192.168.1.20:8080`

### `GET /api/v1/health`

Public. No ledger data.

```shell
curl --fail --show-error http://PHONE_WIFI_IP:8080/api/v1/health
```

### `GET /api/v1/transactions`

Requires `Authorization: Bearer <PIN>`.

Query params:

- `afterUpdatedAtEpochMs` default `0`
- `afterId` default empty
- `limit` default `100`, max `500`

Returns reviewed transactions ordered by `(updatedAtEpochMs, id)`, including tombstones (`deletedAtEpochMs != null`). Each item may include `descriptionRaw` — the linked alert’s `normalizedText` (or `text`) so the dashboard can show notification / statement content — and `isPossibleDuplicate`. A missing duplicate field from an older phone means `false`; clients should exclude flagged rows from spend totals.

```shell
curl --fail --show-error \
  -H 'Authorization: Bearer 0427' \
  'http://PHONE_WIFI_IP:8080/api/v1/transactions?afterUpdatedAtEpochMs=0&afterId=&limit=100'
```

### `POST /api/v1/transactions`

Requires `Authorization: Bearer <PIN>`. Creates a reviewed ledger row (same path as Home **Add a spend**). Not last-write-wins — always a new id. `201` + the mapped transaction. Optional `accountId` must already exist.

Body:

```json
{
  "amountMinor": 7500,
  "merchantName": "Kirana",
  "type": "DEBIT",
  "channel": "UNKNOWN",
  "instrumentLastDigits": null,
  "accountId": null,
  "categoryId": "groceries",
  "note": null,
  "tags": [],
  "occurredAtEpochMs": null
}
```

`amountMinor` must be > 0 (paise). `type` is `DEBIT`, `CREDIT`, or `TRANSFER`. `channel` defaults to `UNKNOWN`. `occurredAtEpochMs` defaults to now. Synthetic alert uses `sourcePackage` `manual.entry`.

```shell
curl --fail --show-error \
  -H 'Authorization: Bearer 0427' \
  -H 'Content-Type: application/json' \
  -d '{"amountMinor":7500,"merchantName":"Kirana","type":"DEBIT"}' \
  http://PHONE_WIFI_IP:8080/api/v1/transactions
```

### `PUT /api/v1/transactions/{id}/category`

Body:

```json
{"categoryId":"dining","updatedAtEpochMs":1783890000000}
```

`categoryId` may be `null` to clear. Update applies only when:

- the row exists
- `isReviewed = 1`
- `deletedAtEpochMs IS NULL`
- incoming `updatedAtEpochMs` is strictly greater than the stored value

### `GET` / `PUT /api/v1/categories`

Replace-all catalog of ledger categories (built-in seeds plus user-created). Max 64 rows. `id` 1..128 characters, `label` 1..64 characters. Phone Room is source of truth. Creating or renaming categories on the phone Inbox writes Room directly; `PUT` is for replace-all sync, not required for phone CRUD. The dashboard `fetchCategories` treats a missing route (`404`) as an empty catalog and falls back to the built-in ids (including `refund`, `cashback`, `repayment`) so older APKs still connect.

```shell
curl --fail --show-error \
  -H 'Authorization: Bearer 0427' \
  http://PHONE_WIFI_IP:8080/api/v1/categories
```

```json
{
  "items": [
    {"id":"dining","label":"Dining","position":0,"isBuiltIn":true,"updatedAtEpochMs":0},
    {"id":"pets","label":"Pets","position":10,"isBuiltIn":false,"updatedAtEpochMs":1783890000000,"emoji":"🐾"}
  ]
}
```

PUT body uses `{"categories":[...]}` (no `updatedAtEpochMs`; the phone stamps it).

`emoji` is optional on each row. Absent or `null` keeps the stored emoji (so older clients do not wipe it), `""` clears it, and any other value must be one emoji (one grapheme, at most 16 UTF-16 chars). An invalid emoji, or an emoji on a built-in category, returns `400`. Built-ins always read back `null`.

`GET /api/v1/statements` includes the original `dueDateEpochMs` and an `isOverdue` boolean derived from the phone clock. `GET /api/v1/budgets` includes the phone-computed `monthSpendMinor` and signed `remainingMinor` when budgets are configured.

### `GET /api/v1/counterparties`

Read page of learned counterparties and their identifiers. Same cursor params as transactions (`afterUpdatedAtEpochMs`, `afterId`, `limit`). Identifiers are returned in full, matching the phone. The dashboard Counterparties view (`#/counterparties`) lists live rows. Writes go through the `/api/v1/payees` routes below.

```shell
curl --fail --show-error \
  -H 'Authorization: Bearer 0427' \
  'http://PHONE_WIFI_IP:8080/api/v1/counterparties?afterUpdatedAtEpochMs=0&afterId=&limit=100'
```

### `DELETE /api/v1/transactions/{id}`

Body:

```json
{"updatedAtEpochMs":1783890000000}
```

Soft-deletes when the incoming timestamp is strictly newer.

### `GET` / `POST` / `PUT /api/v1/accounts[/{id}]`

Account rows carry an optional `statementDay` (credit-card cycle closing day, 1–31, user-set on the phone's card-detail edit sheet; `null` = not set). Older phones omit it and older clients may leave it out:

- `GET` includes `"statementDay": 4` or `null`.
- `POST` accepts an optional `statementDay` (1–31 or `null`); anything else is `400`.
- `PUT` without the key keeps the phone's stored value, so an older dashboard never wipes it; `null` clears it; 1–31 sets it; anything else is `400`. Non-credit-card kinds always store `null`.

When no user value is set, the phone and dashboard learn the day from the latest live statement's `statementDateEpochMs` (IST day of month). They never guess it from the due date.

Account rows also carry an optional `pointValueMilliRupees` (value of one reward point in milli-rupees, ₹0.25 = `250`; `null` = not set). Account `PUT` never changes it; use the rewards route below.

### `GET` / `POST /api/v1/rewards`, `DELETE /api/v1/rewards/{id}`, `PUT /api/v1/rewards/value/{accountId}`

Manual points ledger for credit cards (`reward_entries`). PIN-guarded like every other route.

- `GET ?afterUpdatedAtEpochMs=0` returns `{ "items": [{ id, accountId, kind, points, occurredAtEpochMs, note, updatedAtEpochMs, deletedAtEpochMs }] }`, tombstones included. `kind` is `EARNED`, `REDEEMED`, `EXPIRED`, or `BALANCE` (a statement balance snapshot).
- `POST` body `{ accountId, kind, points, occurredAtEpochMs, note? }` returns `201` with the created entry. Unknown kind, or points outside 1–100,000,000 (0–100,000,000 for `BALANCE`), is `400`; a missing, deleted, or non-credit-card account is `404`.
- `DELETE` soft-deletes (`204`, or `404`). The phone's Undo restores it with a newer `updatedAtEpochMs`.
- `PUT /value/{accountId}` body `{ "pointValueMilliRupees": 250 }` sets the value; `null` or `{}` clears it; outside 1–100,000 is `400`; an unknown, deleted, or non-credit-card account is `404`.

The balance is the latest `BALANCE` snapshot at or before now plus later earned minus redeemed and expired, floored at 0. Points are never added across cards.

`GET /api/v1/rewards/statements` returns `{ "items": [{ id, accountId, sourceBankCode, periodStartEpochMs, periodEndEpochMs, cashbackMinor, pointsEarned, pointsLabel, interestMinor, feesMinor, gstMinor, rewardEntryId, updatedAtEpochMs }] }`: the rewards and charges saved from imported card statements (`statement_summaries`). Each figure is `null` when the statement does not print it. There is no delete; a re-import of the same statement updates its row. Older phones answer `404`, which the dashboard reads as none.

### `PUT /api/v1/statements/{id}/payment`

Body:

```json
{"paidMinor":1250000,"status":"PAID","updatedAtEpochMs":1783890000000}
```

`status` must be `OPEN`, `PARTIAL`, `OVERDUE`, or `PAID`. LWW applies when the incoming timestamp is strictly newer. Dashboard mark-paid / undo-paid use this route. A value that differs from the statement's linked repayments (`statement_payments`) is kept as a user override; repayment relinks do not overwrite it.

### `POST /api/v1/imports/statements`

Bulk-import reviewed ledger rows from a browser-parsed bank statement. Accepts `sourceBankCode` **SBI** (savings), **HDFC** or **SLICE** (credit card text/PDF via dashboard parsers).

The dashboard **Import** page (`#/import`) unlocks the PDF in-browser (password defaults to the filename stem, overrideable), runs the statement parser registry, previews rows, then posts structured transactions here. The PDF bytes never leave the browser; only parsed fields cross Sync Mode.

Body (abridged):

```json
{
  "sourceBankCode": "SBI",
  "accountId": "33333333-3333-3333-3333-333333333333",
  "statementFromEpochMs": 1775000000000,
  "statementToEpochMs": 1784300000000,
  "transactions": [
    {
      "occurredAtEpochMs": 1775003400000,
      "type": "DEBIT",
      "amountMinor": 99680,
      "currencyCode": "INR",
      "channel": "UPI",
      "instrumentType": "ACCOUNT",
      "instrumentLastDigits": "7310",
      "merchantName": "amazon",
      "reference": "600000000001",
      "availableBalanceMinor": 464668,
      "descriptionRaw": "UPI/DR/600000000001/amazon"
    }
  ]
}
```

Rules:

- Max 5000 transactions per request; each `amountMinor` must be `> 0`.
- Inserts synthetic `captured_alerts` rows (`sourcePackage = statement.import.<bank>`) so existing `sourceAlertId` FK stays satisfied.
- Imported transactions are `isReviewed = true` so they appear in sync/ledger/analytics immediately.
- **M2 reconciliation** per line (after fingerprint check):
  1. Same statement fingerprint → `skippedDuplicate` (idempotent re-import).
  2. Else match a **non-import** notification txn: unique `reference`+`type`+`amountMinor`, else unique `accountId`+`type`+`amountMinor` on the same Asia/Kolkata calendar day → `matched` (no insert). A matched line may add STATEMENT-sourced VPA or phone identifiers from `descriptionRaw` onto that row’s counterparty at confidence 0.5. It does not create a counterparty, restore a forgotten identifier, or move an identifier that already belongs to someone else. A miss that inserts `statement_only` does not learn.
  3. Else insert with tag `statement_only` (capture miss) → `inserted` / `missed` (list capped at 50).
- Optional `rewards` (card statements): `{ cashbackMinor, pointsEarned, pointsLabel, interestMinor, feesMinor, gstMinor }`, each `null` when not printed. It needs `statementFromEpochMs` ≤ `statementToEpochMs` and a credit-card `accountId`; amounts must be ≥ 0, points 0–100,000,000, and `pointsLabel` at most 32 characters, else `400`. In the same Room transaction as the rows, the phone upserts one `statement_summaries` row per card and `statementToEpochMs`. The first time a statement with points > 0 is saved, it also adds one `EARNED` points entry dated at the period end (never in the future), note "From statement". A re-import updates the figures but never adds points again or brings back an entry the user deleted. Absent or `null` saves no summary. The dashboard sends `rewards` only when the import goes into a credit card and both period dates were read (`rewardsToSave` in `statements/registry.ts`), so a card statement imported into a bank account still imports its rows.

Response:

```json
{
  "inserted": 3,
  "matched": 13,
  "skippedDuplicate": 0,
  "duplicateIds": [],
  "matchedIds": ["…"],
  "missed": [
    {
      "descriptionRaw": "ATM WDL …",
      "amountMinor": 200000,
      "type": "DEBIT",
      "occurredAtEpochMs": 1775003400000
    }
  ]
}
```

### Status codes

| Code | Meaning |
| --- | --- |
| 200 | Success |
| 400 | Invalid / timestamp / limit validation failure |
| 401 | Missing or wrong PIN |
| 404 | Unknown transaction id |
| 409 | Row changed since the client read it (`expectedUpdatedAtEpochMs`), or stale/equal LWW timestamp; body includes current revision |
| 422 | Category write against pending or deleted row |
| 429 | PIN locked after repeated failures |

### Expected version

A newer `updatedAtEpochMs` alone cannot tell that a phone edit happened after the client read the row. Every change to an existing row (transaction category, annotations, edit, delete, restore; Inbox actions; accounts and identifiers; statements and payments; payees) therefore accepts an optional query parameter:

`?expectedUpdatedAtEpochMs=<the row's updatedAtEpochMs the client read>`

When the stored revision differs, the phone changes nothing and answers `409` with `currentUpdatedAtEpochMs`. Old clients that omit it keep plain last-write-wins. The check is shared (`isExpectedVersion` in `SyncParity.kt`, also run by `isNewerWrite`). Versioned requests are serialised, but a phone edit landing between the check and the write is not locked out.

The web client (`send` in `syncClient.ts`) treats a body's `updatedAtEpochMs` as the version read: it sends it as `expectedUpdatedAtEpochMs` and stamps the body with a newer write time. A response's `updatedAtEpochMs` is the version to use for the next change or Undo. On `409` the web reloads and offers **Save mine** where it can; it never retries by itself.

## Phone actions over Sync

These routes run the same repository calls as the phone screens. All need the PIN. Web client: `web/src/lib/api/parity/`.

**Plain-HTTP note:** `GET /inbox` and `GET /alerts` send the bank message, including messages the parser could not read, and a `privacy=full` export sends unmasked identifiers. They travel unencrypted over the LAN. Use a trusted network only.

Rules shared by the routes:

- A change to an existing row takes `updatedAtEpochMs`, which must be strictly newer than the row's (`409` otherwise, `404` if the row is gone). Alerts, undo of a merge/split/identifier, `link-own-vpa`, `apply-to-similar`, identifier add, settings and import carry no timestamp.
- `422` bodies are `{ "error": "<code>", "accountId", "periodEndEpochMs" }`: the action does not apply to the row as it is.

### Inbox

| Route | Body / notes |
| --- | --- |
| `GET /api/v1/inbox` | Unreviewed parsed candidates with bank message, confidence, parse reasons, duplicate twin, suggested category, `creditLimitAccountId`, `needsAccountChoice`; plus `rankedCategoryIds` |
| `GET /api/v1/inbox/{id}/preview?categoryId=` | Month spend and budget after approving, category streak |
| `POST /api/v1/inbox/{id}/approve` | `{ categoryId?, creditLimitMinor?, updatedAtEpochMs }`. `credit_limit_required` until a limit is sent. No `categoryId` files under the suggestion; own transfers (`isTransfer`) file as transfers. The phone's bulk approve skips transfers and possible duplicates |
| `POST /api/v1/inbox/{id}/discard`, `/restore` | Discard (also "Same spend") and its undo |
| `POST /api/v1/inbox/{id}/unapprove` | Reviewed row back to Inbox |
| `POST /api/v1/inbox/{id}/not-duplicate`, `/duplicate-restore` | Clear the flag; undo with `duplicateOfId` |
| `POST /api/v1/inbox/{id}/account` | `{ accountId }` or `{ newAccount: { kind, bankCode, lastDigits } }`, `rememberAlias` |
| `POST /api/v1/inbox/clear` | Removes all Inbox alerts, unreadable ones included |

Edit and approve is `PUT /api/v1/transactions/{id}`.

### Unreadable alerts

| Route | Body / notes |
| --- | --- |
| `GET /api/v1/alerts` | Message, `teachText`, tap-able `tokens`, suggested amount and direction. `blockedReason` is `foreign_amount` or `not_teachable` |
| `POST /api/v1/alerts/{id}/teach` | `{ spans: [{ start, end, slot }], approve }`. Status `approved`, `saved` or `credit_limit_required` |
| `POST /api/v1/alerts/{id}/sample` | Synthetic sample of the format |
| `POST /api/v1/alerts/{id}/dismiss`, `/restore` | Dismiss and undo |
| `POST /api/v1/alerts/reparse` | Re-runs the parser |

### Spends

| Route | Body / notes |
| --- | --- |
| `PUT /api/v1/transactions/{id}` | Whole edit form (`amountMinor`, `merchantName`, `type`, `channel`, `instrumentLastDigits`, `accountId`, `transferCounterpartyAccountId`, `note`, `tags`, `categoryId`, `occurredAtEpochMs`, `rememberAccountDigits`, `creditLimitMinor`). Marks the row reviewed. Returns `counterpartyId` and `similarCount` |
| `POST /api/v1/transactions/{id}/restore` | Undo of a delete |

`POST /api/v1/transactions` also accepts `transferCounterpartyAccountId`.

### Payees

| Route | Body / notes |
| --- | --- |
| `GET /api/v1/payees/{id}` | Category, auto-file, `canEdit`, `similarCount` |
| `GET /api/v1/payees/unlinked-vpas`, `/vpa-preview?vpa=` | For the link-UPI sheet |
| `POST /api/v1/payees` | `{ displayName, kind: PERSON or MERCHANT }` |
| `PUT /{id}/name`, `POST /{id}/name/undo` | Rename; undo with `previousName` |
| `POST /{id}/merge`, `/merge/undo` | `{ intoId }`; send the returned object back to undo |
| `POST /{id}/split`, `/split/undo` | `{ identifierIds, newName }` |
| `POST /{id}/vpa` | `{ vpa, applyToPast }` |
| `POST /link-own-vpa` | `{ accountId, vpa, applyToPast }` |
| `POST /{id}/identifiers/forget`, `/restore` | `identifierIds: null` forgets all |
| `PUT /{id}/auto-file` | `{ isAllowed }` |
| `PUT /{id}/default-category` | As on the phone, an existing payee rule is kept; the response says which category applies |
| `POST /{id}/apply-to-similar` | Apply the payee name to similar rows |

(Paths without a prefix are under `/api/v1/payees`.) The user's own accounts answer `own_account`.

### Accounts

`GET /api/v1/accounts` adds `isOwnAccount`. `POST /api/v1/accounts/{id}` now keeps `colorHex`. Archive and restore use the edit routes; delete is the existing `DELETE`.

| Route | Body / notes |
| --- | --- |
| `PUT /api/v1/accounts/{id}/details` | The phone's full edit (also approve / unarchive), including bank, digits, kind, `utilizationTargetPercent`. `identity_conflict` |
| `POST /api/v1/accounts/{id}/merge-into` | `{ targetId }`. `merge_unavailable`, `statement_overlap` |
| `GET` / `POST /api/v1/accounts/{id}/identifiers` | `{ bankCode, digits }` issuer alias |
| `DELETE .../identifiers/{identifierId}`, `POST .../restore` | Remove and undo |
| `PUT /api/v1/accounts/{id}/own-account` | `{ isOwn }` |
| `PUT /api/v1/accounts/{id}/utilization-target` | `{ percent }`, 0 = off |
| `POST /api/v1/rewards/{id}/restore` | Undo of a points entry delete |

### Bills

`GET /api/v1/statements` adds `linkedMinor` and `handPayments`.

| Route | Body / notes |
| --- | --- |
| `POST /api/v1/statements/{id}/record-payment` | `{ amountMinor }`, 1..outstanding. Returns `previous` |
| `POST /api/v1/statements/{id}/mark-paid` | Returns `previous` |
| `POST /api/v1/statements/{id}/reopen` | |
| `POST /api/v1/statements/{id}/restore-payment` | `{ previous }` |

### Data and settings

| Route | Body / notes |
| --- | --- |
| `GET /api/v1/exports/ledger.csv?privacy=masked\|full&includePending=&includeUnmatched=` | Same file as the phone; confirm with the user before `full` |
| `GET /api/v1/exports/card-statements.csv?privacy=` | |
| `POST /api/v1/imports/ledger` | Raw CSV body, at most 10 MB (`413`) |
| `GET` / `PUT /api/v1/settings` | `autoFileFamiliarSpends`, `dueRemindersEnabled` (partial PUT). Remote enable cannot prompt for notification permission |

Notification access, battery settings, Sync start/stop/PIN, theme and Inbox layout stay on the phone. `PUT /api/v1/rules` keeps each rule's payee link.

## Auth model

- PIN is generated with `SecureRandom` when Sync Mode starts.
- PIN lives only in memory and is cleared on stop.
- Comparison is constant-time.
- Five consecutive failures lock auth for 30 seconds.
- Transport is plain HTTP on the local LAN. Use only on a trusted network. A 4-digit PIN is intentionally short for an attended session, not a remote-security boundary.

## Discovery

The phone advertises DNS-SD service name `Ftracker` with type `_http._tcp.` on port 8080.

Browsers generally cannot resolve this to a hostname automatically. Always use the displayed IP URL. Optional discovery checks:

```shell
# macOS
dns-sd -B _http._tcp. local.

# Linux
avahi-browse -rt _http._tcp
```

If discovery fails, Sync Mode still works through the IP fallback URL.

## Binding note

The server binds `0.0.0.0:8080` so loopback, Wi‑Fi, and hotspot interfaces are reachable. The Settings URL prefers a site-local LAN IPv4 when one exists; otherwise it shows `http://127.0.0.1:8080` for same-device browsing.

## Troubleshooting

- **Laptop cannot connect:** disable router AP/client isolation; confirm both devices are on the same LAN or hotspot; check laptop firewall.
- **No LAN address:** Sync Mode still starts; open `http://127.0.0.1:8080` on this phone.
- **401:** copy the current PIN from Settings; PINs rotate every start.
- **429:** wait 30 seconds after repeated wrong PIN attempts.
- **Android 17 follow-up:** when targeting API 37+, local-network permission (`ACCESS_LOCAL_NETWORK`) will need an explicit runtime flow.

## Verification checklist

```shell
cd mobile
./gradlew :app:testDebugUnitTest :app:assembleDebug
# with a device/emulator:
./gradlew :app:connectedDebugAndroidTest
```

Physical-device checks:

1. Start Sync Mode, curl health without auth.
2. Curl transactions with the PIN against real reviewed Room rows.
3. PUT a newer category on a reviewed row, then PUT an equal/older timestamp and expect `409`.
4. GET `/api/v1/categories` and confirm the seeded catalog (plus any phone-created rows).
5. DELETE with a newer timestamp and confirm the tombstone appears in the next GET.
6. Stop Sync Mode and confirm the port no longer answers.
7. Disconnect Wi‑Fi during an active session and confirm Sync Mode keeps running; same-device loopback still works.
