# Ftracker

Local-first India/INR expense and credit-card tracker. The **Android phone is the source of truth**. The Svelte dashboard is a temporary LAN client of the phone’s Sync Mode HTTP server. There is no cloud backend.

Cursor: read this file first. Then open the nested `AGENTS.md` in the tree you are editing (`mobile/` or `web/`). Open human docs only for the slice you are changing. For product completeness or phone UX work, open one living audit in `docs/canvases/` (see table below) — not both unless the task spans gaps and daily-use UX.

## Start here: pending work

Before starting implementation work, open [`docs/planning/pending.md`](docs/planning/pending.md). Unless Harsh names a different task, take the **first unchecked slice**, implement it on a fresh `fix/` or `feat/` branch from `origin/main` per that file's workflow (one slice per PR, label `READY TO MERGE`, green CI), and tick its checkbox with the PR number in the same PR. Skip this for Q&A, reviews, or plan-only asks.

Parser, account-matching and counterparty work (P0b slices) follows [`docs/features/parsing-identity-plan.md`](docs/features/parsing-identity-plan.md). For any UI change in those slices, build from the Figma page "Parsing & identity mapping — Dec 2026" (https://www.figma.com/design/OCEPKwkGXRPi5mPAiamgTD/?node-id=2137-2196) and the tokens in `design-tokens.mdc`.

## Instruction stack

| Layer | Role |
| --- | --- |
| This file | Repo map, product constraints, where to look, commands |
| `mobile/AGENTS.md`, `web/AGENTS.md` | Package conventions; **win on conflict** with this file |
| `.cursor/skills/ship-task` | Auto-applied for implementation work: test, bug-plan, fix, then update slice docs + living audits, then commit on a feature branch, push, and open a PR. Skip for Q&A, plan-only, or reviews. |
| `.cursor/rules/*.mdc` | Rules; see "How agents work here" |
| `docs/canvases/` | Living audits (git): plan vs code, real-user phone UX. Read before product/UX work. Update after e2e is green and every bug found in testing is fixed (same gate as slice docs). |

Do not invent a cloud API, SMS inbox reader, Jetpack Compose UI, extra Gradle modules. The design system is the 2026 Figma redesign, via `design-tokens.mdc`.

## How agents work here

- Rules (`.cursor/rules/`): [`ponytail`](.cursor/rules/ponytail.mdc) (simplicity), [`privacy-fixtures`](.cursor/rules/privacy-fixtures.mdc) (no real data), [`ledger-invariants`](.cursor/rules/ledger-invariants.mdc) (money/sync/Room), [`design-tokens`](.cursor/rules/design-tokens.mdc) (UI), plus [`android`](.cursor/rules/android.mdc), [`web`](.cursor/rules/web.mdc), [`finance-ui-ux`](.cursor/rules/finance-ui-ux.mdc).
- Flow: work on a `fix/<slug>` or `feat/<slug>` branch, never `main`. Test, update docs, commit, push the branch, open a PR with `gh` ([`ship-task`](.cursor/skills/ship-task/SKILL.md)).
- CI ([`ci.yml`](.github/workflows/ci.yml)) runs on every push to `main`, and on PRs only once they have the `READY TO MERGE` label (jobs are skipped until then): mobile unit tests + lint, web test/check/build. Keep it green.

## Product constraints (do not regress)

- Money is `Long` **paise** (`amountMinor`). Never `Double`/`Float` for amounts.
- Currency is INR. Statement-day matching uses `Asia/Kolkata` (`StatementLineMatcher.IST`).
- Android auto-backup is off (`allowBackup=false`). Do not turn it on. CSV export and ledger CSV import are the portability path; encrypted backup is still future work.
- Notification listener only — no `READ_SMS` / `RECEIVE_SMS` unless the user explicitly asks and accepts the permission tradeoff.
- Sync Mode is an **attended** LAN session: explicit start/stop, in-memory 4-digit PIN, plain HTTP, CORS only for Vite `localhost:5173` / `127.0.0.1:5173`. PIN is never persisted (phone or browser).
- Sync mutations are last-write-wins on `updatedAtEpochMs` (strictly newer). Stale writes return `409`, as do writes whose `expectedUpdatedAtEpochMs` is not the stored version.
- Soft-delete with `deletedAtEpochMs`. Sync GET includes tombstones.
- “Needs a category” means reviewed ledger rows with `categoryId == null`. **Inbox** (phone and web) is unreviewed notification candidates (`isReviewed = false`). The web has full parity with the phone's screens and actions, except notification access, battery settings, Sync start/stop/PIN, theme and the Inbox layout preference. Inbox defaults to a swipe-to-approve card queue for parsed items (right approve, left discard); compact view is the list with filters, selection, and the same swipe map.
- Home **Add a spend** (and Sync `POST /api/v1/transactions`) inserts a reviewed ledger row. It is not an Inbox candidate. Cash without an account still counts in period spend and the Home this-month list.
- Mark-paid updates local statement `paidMinor`/`status`. It does not pay a bank.
- Charts need a text takeaway plus a table/list alternative. Color is never the only signal for income/expense/usage.
- Prefer undo for reversible delete/recategorize. Confirm irreversible bulk delete, export, or permission-sensitive actions.

## Repository layout

```text
ftracker/
  mobile/                 # Android app (Kotlin, one `:app` module)
  web/                    # Svelte 5 + Vite SPA (packaged into the APK)
  statement_examples/     # Redacted PDF/text fixtures for statement parsers
  .github/workflows/      # CI (mobile + web)
  .cursor/rules/          # Agent rules
  docs/canvases/          # Living plan-gap + phone UX audits (tracked)
  docs/planning/          # pending.md: ordered slices still to implement
  AGENTS.md               # This file
```

There is no root Gradle or npm workspace. `mobile/` and `web/` are sibling projects that meet at Sync Mode and `copyDashboardAssets`.

### Canonical human docs (open the one you need)

| Topic | File |
| --- | --- |
| Android setup, ADB, debug vs release ids | `mobile/docs/setup.md` |
| Parser flow, adding a bank regex | `mobile/docs/transaction_parser.md` |
| Regex IDs + ADB fixtures | `mobile/docs/supported_transaction_patterns.md` |
| Ktor Sync API, PIN, import reconciliation | `mobile/docs/local_sync.md` |
| Phone Inbox (card + compact, categories) | `mobile/docs/inbox.md` |
| CSV export and import contract | `mobile/docs/csv_export.md` |
| Dashboard implementation | `web/README.md` |
| Design tokens (names, roles, unmapped) | `docs/design-tokens.md` (rule: `.cursor/rules/design-tokens.mdc`) |
| Plan vs implementation gaps | `docs/canvases/plan-implementation-gaps.canvas.tsx` |
| Real-user phone UX audit | `docs/canvases/real-user-ux-audit.canvas.tsx` |
| Pending work, in order (start here) | `docs/planning/pending.md` |
| Parser accuracy findings and first-fix plan | `docs/features/parser-accuracy-plan.md` |
| Spending insights (periods, combined vs card, rewards) | `docs/features/spending-insights.md` |

## Runtime architecture

```text
Bank/UPI notification
        → FtrackerNotificationListener
        → RegexTransactionParser (NFKC + gate + first regex win)
        → RoomTransactionInboxRepository.capture
        → Room (captured_alerts, transactions, accounts, card_statements)

Settings → Start Sync Mode → SyncForegroundService → Ktor :8080
        → web SPA (same-origin from APK, or Vite :5173 via CORS)
        → ledger.svelte.ts pull/push
```

**Statement import:** PDF bytes stay in the browser (`web/src/lib/statements/*`). Only parsed rows POST to `POST /api/v1/imports/statements`. Phone reconciles against notification captures (`StatementLineMatcher`); misses insert as reviewed rows tagged `statement_only`.

**Spend math:** period spend = reviewed DEBIT (except `repayment` / `bill_payment` tags) − reviewed CREDIT tagged `refund` or `cashback`, floored at ₹0 (refunds larger than spends show ₹0, on phone and web). Unreviewed Inbox rows and flagged possible-duplicates (`possibleDuplicateOfId`) are excluded. Possible duplicates are flagged by a valid explicit reference (UPI Ref / UTR / Ref No) with matching type, amount, and a ±3-day IST window, or by the same identified account (or, when either row has no identified account, the same source bank), amount, close occurrence time, and similar merchant when known (known gateway prefixes like `RSP*` and legal suffixes like `PVT LTD` are ignored). The same notification text re-posted under a new key within ±60 s is stored once (Gmail re-posts one email). Approving a flagged row as a new spend clears the duplicate flag so it counts in spend and sync totals. Untagged credits (salary, UPI receive) do not reduce spend. Refund / cashback / repayment / bill-payment captures auto-categorize and auto-approve (skip Inbox) unless flagged as a possible duplicate or parser confidence is below 0.70; cashback and repayment with no identified account wait in Inbox. Familiar merchant debits can also skip Inbox (`FamiliarSpendAutoApprove`) when Settings → Auto-file familiar spends is on, tagged `auto_filed`. See `PeriodSpend` and `MoneyInSignals`.

## Data (Room v26)

Database: `FtrackerDatabase` → `mobile/schemas/com.ftracker.mobile.core.database.FtrackerDatabase/`. Schema export is required. Never bump `version` without a `Migration` and a new JSON schema.

| Table | Purpose |
| --- | --- |
| `captured_alerts` | Raw finance-like notifications (matched and unmatched) |
| `transaction_facts` | Identifier facts extracted from captured transactions (VPA, masks, IFSC, UTR/RRN/order, gateway); full on-device values |
| `transactions` | Candidates + reviewed ledger; FK to alert + optional account |
| `counterparties` | Merchant/person identity, default category, and timestamps; written when the user approves a row with a merchant; `isAutoApproveAllowed` (default on) lets one payee opt out of familiar auto-file |
| `counterparty_identifiers` | VPA and NAME_ALIAS identifiers stored in full with USER/PARSER source and timestamps |
| `accounts` | Unique `(bankCode, lastDigits, kind)`; `isApproved` gate; optional user-set `statementDay` (card cycle closing day, 1–31); optional `pointValueMilliRupees` (value of one reward point, ₹0.25 = 250). A merged tombstone keeps `mergedIntoAccountId` locally so issuer alerts reach the surviving card. `isOwnAccount` (default on); off stops own-transfer proposals to it. |
| `account_identifiers` | Extra account identity (`ISSUER_ALIAS` `"BANK:digits"` written on card merge; last digits stay on `accounts`) |
| `reward_entries` | Manual points ledger per credit card: `EARNED` / `REDEEMED` / `EXPIRED` / `BALANCE` snapshot; soft-delete |
| `statement_summaries` | Rewards and charges from an imported card statement (cashback, points earned, interest, fees, GST; null = not printed); one per `(accountId, periodEndEpochMs)`, a re-import updates it; `rewardEntryId` is the one `EARNED` entry it created |
| `card_statements` | Total/min due, due date, paid, status |
| `statement_payments` | Repayment → statement links `(statementId, transactionId, amountMinor)`; rebuilt per card by `StatementPaymentLinker`, which derives `paidMinor`/status unless the user set them |
| `statement_hand_payments` | Phone-only hand-recorded part payments; they add to detected repayments, and a matching repayment (same amount within −7/+3 days) counts once |
| `category_budgets` | Category caps (phone is SoT when Sync is connected) |
| `merchant_rules` | Merchant substring → categoryId |
| `ledger_categories` | User-editable category catalog (seeded with the 13 built-in ids); optional `emoji` for custom rows |
| `user_alert_templates` | Local teach-the-parser rules: sender + token template. Never uploaded. |

Transaction extras: `note`, `tagsJson` (normalized lowercase tags, max 8 × 32 chars), and `isTimeUnknown`. Known tags: `refund`, `cashback`, `repayment`, `bill_payment`, `statement_only`, `auto_filed`, and the user-set money kinds `own_transfer`, `investment`, `split_payback`, `one_off` (plus the `not_one_off` and `not_recurring` corrections). All spend rules go through `SpendFilter` (web `spendKindOf`).

Manual composition root: `FtrackerApplication`. ViewModels read repositories from the `Application`. Do not add Hilt/Koin unless asked.

## Where to look

| Task | Start here |
| --- | --- |
| New bank **notification** format | `IndianBankTransactionPatterns.kt` + synthetic fixtures in `RegexTransactionParserTest.kt` / `EmailAlertParsingTest.kt` and `parser-corpus/*.jsonl` |
| Notification capture / inbox review | `FtrackerNotificationListener.kt`, `CaptureHeartbeat`, `RoomTransactionInboxRepository.kt`, `feature/notifications/` (UX: `mobile/docs/inbox.md`) |
| Category catalog | `CategoryStore` / `ledger_categories`; Sync `GET`/`PUT /api/v1/categories` |
| Phone budgets / merchant rules | Spends → Organise → Budgets / Rules; `feature/budgets/presentation`, `feature/rules/presentation` |
| Sync HTTP API | `core/network/SyncApi.kt`, `web/src/lib/api/syncClient.ts` |
| LWW category / notes / delete | `TransactionInboxRepository` + `SyncApi.kt` |
| Statement PDF parse (browser) | `web/src/lib/statements/registry.ts` |
| Import + match to notifications | `StatementLineMatcher.kt`, `POST /imports/statements` |
| Card rewards / return rate | `RewardsSummary.kt` (phone), `cardRewards` in `web/src/lib/analytics/cardMetrics.ts`; parity `rewards.fixture.json` |
| Card utilization / available | `AccountMetrics.kt` (phone), `web/src/lib/analytics/cardMetrics.ts` |
| Due timeline | `feature/accounts/domain/DueTimeline.kt`, `web/src/lib/analytics/dueTimeline.ts` |
| Home period hero | `feature/home/domain/PeriodSpend.kt` |
| Home this-month ledger | `HomeLedgerItems`, Home search + tap-to-edit |
| Manual spend create | `TransactionInboxRepository.createManual`, Home **Add a spend**, `POST /api/v1/transactions` |
| Dashboard filters / spend | `web/src/lib/analytics/dashboardFilters.ts`, `aggregates.ts` |
| Hash routes / shell | `web/src/lib/router.ts`, `web/src/App.svelte` |
| CSV export / import | `CsvLedgerExporter.kt`, `CsvLedgerParser.kt` |
| Room migration | `FtrackerDatabase.kt` + `FtrackerDatabaseMigrationTest.kt` |
| Is this feature shipped / still a gap? | `docs/canvases/plan-implementation-gaps.canvas.tsx` |
| Phone daily-use UX / copy / layout issues | `docs/canvases/real-user-ux-audit.canvas.tsx` |

## Commands

### Web (`web/`)

```bash
cd web
npm install
npm run dev          # Vite :5173
npm test             # vitest run
npm run check        # svelte-check
npm run build        # dist/ copied into the APK on next mobile build
```

Optional: `web/.env.local` with `VITE_SYNC_ORIGIN=http://PHONE_IP:8080` so the Vite proxy targets the phone.

### Android (`mobile/`)

```bash
cd mobile
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:installDebug
# device/emulator:
./gradlew :app:connectedDebugAndroidTest
```

Debug application id is `com.ftracker.mobile.debug` (launcher **Ftracker Dev**). Release is `com.ftracker.mobile`. Do not run Sync Mode on both at once (both bind `8080`).

```bash
adb shell am start -n com.ftracker.mobile.debug/com.ftracker.mobile.MainActivity
```

## Security and privacy

- Do not log PINs, full account numbers, or raw alert bodies in new code.
- Do not commit `.env`, `.env.local`, or unredacted statements. Fixtures in `statement_examples/` and parser tests must stay redacted.
- Sync is trusted-LAN only. Do not add remote auth, accounts, or telemetry.
- Constant-time PIN compare already exists (`SyncPin`). Keep lockout behavior.

## Definition of done

- Touched parser/sync/money/tag logic has a unit test (or androidTest for Room).
- UI still answers: what happened, is data safe, what next.
- No new dependency or module without a demonstrated need.
- If you change Sync JSON, update both `SyncApi.kt` / `SyncApiModels.kt` and `web/src/lib/api/types.ts` + `syncClient.ts`.
- If you change a convention, update this file or the nested `AGENTS.md` in the same change.
- After e2e is green and every bug found in testing is fixed: update the slice’s human docs (`mobile/docs/*`, `web/README.md`, nested `AGENTS.md` as needed) to match shipped behavior. Do not write those docs from a still-red or half-fixed change.
- If the change closes, opens, or retargets a listed gap or phone UX issue, update `docs/canvases/` at that same point (and mirror to the Cursor `canvases/` folder). Do not treat a still-open canvas blocker as done.
