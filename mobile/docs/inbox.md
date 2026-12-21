# Transaction Inbox

The phone Inbox reviews **unreviewed** notification captures (`isReviewed = false`). Dashboard “pending review” is different: reviewed ledger rows with `categoryId == null`.

Code: `feature/notifications/` (MVI: `NotificationsFragment` + `NotificationsViewModel`). Persistence: `TransactionInboxRepository`.

## Two views

Default is **card review**. Toolbar title is **Inbox** (same as the nav tab). The list icon switches to **compact view**. The choice is stored in `ftracker_prefs` (`inbox_compact_view`).

### Card review (parsed only)

The review card is a `TriageCardView` in an `InboxSwipeFrameLayout`, above a category tray. The card fits the screen: there is no inner scroll. The swipe area keeps a 260dp minimum only on screens at least 700dp tall; on shorter screens it shrinks to fit (about 194dp at 360x640). Below 700dp of height the filed/count row, the rename hint, and the collapsed alert preview stay hidden (`inbox_review_compact`). A session line shows **Filed n/n** on taller screens. The session lives in the activity-scoped `NotificationsViewModel`, so **Filed n/total** survives leaving Inbox and theme changes (not process death). After the queue reaches zero, the next alert starts a new session at 0 filed. In the category sheet, **Create “…”** title-cases the typed name (`Gym`) before showing and creating it. **N left** counts the cards after the one on screen, so the last card shows **0 left**; **Filed n/total** and the card stack still count the card on screen. The empty **See {month}** label uses IST.

Hero: signed amount, account, last digits labeled **Card** or **Account**, time (date only when the alert had no time), payee. Tap the payee or identifier: a linked counterparty opens detail; an unlinked VPA opens **Who is {VPA}?** so you can link it to a person or merchant, optionally applying the name to past rows. When a stored identifier exists, the card shows it in full: payee or payer VPA, then UTR / reference, then a counterparty account mask. High confidence (≥ 85%) stays quiet. Medium (65–85%) and Low (< 65%) show a chip and a **Why medium?** / **Why low?** line from the stored `parseReasons`. Duplicate rows show a status chip and the duplicate sentence, plus **Not a duplicate** (clears the flag) and **Same as …** (soft-deletes this row, with Undo). Money-in rows show a pill. The card’s content description includes the identifier, confidence chip, why line, duplicate sentence and the money-in pill.

Listener copy matches Home: access off, paused (heartbeat disconnected), or on. Empty Inbox does not repeat **Turn on capture** on the empty-state button — only `enableListenerButton` opens the privacy rationale.

The raw notification (package, title, body) is collapsed behind the alert toggle. **Discard**, **Edit**, and **Approve** sit on the tray. A tap on the toggle still expands the alert. A swipe that starts on the toggle or **Not a duplicate** commits without activating that control.

- Swipe **right** past 30% of the card width (or fling), or tap **Approve**, moves the row to the ledger (`isReviewed = true`) and treats a flagged possible duplicate as a confirmed new spend by clearing its duplicate flag.
- Swipe **left**, or tap **Discard**, rejects the candidate (Room tombstone, not a hard DELETE). A compact toast **Undo** restores it. The toast sits 8dp above the action row while the card is on screen, and 16dp from the bottom when the card is hidden, so Discard / Edit / Approve stay tappable. Swipe the toast horizontally or down, or tap the message, to dismiss without undoing. Undo stays a separate 48dp action for 5s. It fades out with no slide when animators are off.
- Swipe reveal is clipped to the card radius (`radius_lg`). Right reads **Approve** and **as {category}**. Left reads **Discard** and **Undo for 5 s**.
- Approving one row, **Edit**, and bulk approve all check the credit-card limit first. If the card has none, nothing is filed: the swipe snaps back over 240ms and **Add a limit to approve** opens when that snap ends (immediately when animations are off). **Save and approve** writes the limit and then files. Edit calls `editAndApprove` only from that button, after the limit save, in that order. Bulk leaves every selected row that needs a limit unfiled, asks for the first of those, and files the rows that already have a limit only after that save. Cancel, back, and the scrim leave those rows pending, with the counts unchanged and no toast. A failed save keeps the dialog open. If the limit saved and the spend did not file, the dialog stays open and says so.
- The drag crosses the commit point once per crossing (`GESTURE_THRESHOLD_ACTIVATE`, else confirm). Approve uses confirm haptic; discard uses reject. The card rotates up to ±4° across 120dp, and not at all when animators are off. After a commit the card stays off-screen until the next transaction id or an empty queue, with a 1s fallback. Approve, Discard, Edit, and the accessibility actions do nothing while that animation or hold is in progress. The action uses the id captured at commit and is dropped if the visible card has changed.
- **Edit** opens a bottom sheet: amount, merchant, category chips, and Paid with first. Type, channel, last digits, note, tags, transfer counterparty, and the raw alert (title + body, no package) stay behind **More**. Channel labels are words (UPI, Card, Unknown). Header close and **Save and approve** stay pinned. **Save and approve** files the row, after a missing credit-card limit is saved.
- Budgetable catalog categories are keys, all of them, in a vertically paged tray (`categoryKeyPager`, a `RecyclerView` with `PagerSnapHelper`). A page is `inbox_category_key_max` keys in a 4-column grid: one row on short screens, two at 700dp tall and up. Page 1 shows 3 (short) or 7 (tall) categories plus **More**; the rest follow in pages of 4 or 8 (`InboxUiModels.categoryPages`), so pages = ceil((categories + 1) / page size). A vertical swipe on the tray moves one page; it never approves or discards (the swipe area is only the upper card). Dots on the right mark the page (`c_accent_default` current, `c_border_subtle` others) and hide when there is one page; the tray reads "Category page n of m" to screen readers. A new transaction resets to page 1; selecting a key never changes the page. The suggested category (the row's stored category, else a matching merchant rule) is pinned to the first key. The rest follow how often you spent (approved debits only; credits and refunds do not count) in each category in the last 90 days (then most recent use, then catalog order); unused categories keep catalog order. The ranking is read once when the Inbox opens, so it does not reshuffle while you review. Tapping a key only selects it and never moves keys. A pick from **More** is selected on whichever page holds it (the tray does not jump there). Income / refund / cashback / repayment stay off unless already selected. One category per transaction. The selected key is stored on approve. If none is selected, a matching merchant rule may still apply; otherwise the row stays uncategorized.
- **More** opens a bottom sheet in the same usage order: search on top, filters labels, the selected row stays accent/subtle with a check, a miss offers **Create “…”** (suggested emoji), and **Create a category** (last) opens the create dialog: name (24 characters) plus an emoji grid of 24 choices and **Use keyboard emoji**. The emoji follows the name's suggestion (`EmojiSuggester`) until you pick one. **Create** selects the new category for this spend. The sheet says the choice is used when you approve. Tapping a row or creating a category only selects it; the spend stays in the inbox until Approve. The selected category key uses `c_accent_default` with an on-accent label (160ms, scale 0.96→1; color only when animations are off). Suggested keeps the accent stroke. The account line uses the display name alone when that name already ends with the last digits. Channel meta uses words (UPI, Card, Online, …) instead of the enum name.
- Unsupported alerts stay in compact view (hint under the toolbar only when unmatched rows exist). **Teach** opens Teach the parser: mark Amount and Direction (Account, Payee, Reference optional), then **Save as transaction + remember format**. The rule stays on this phone. **Not a transaction** dismisses the alert. **Copy synthetic sample** copies a fake-valued sample only.

Long-press a category key to edit it: **Edit category** with **Delete · Cancel · Save**. Built-in categories show no emoji section. A custom category's emoji replaces the icon on keys, chips, rows, budget bars, rules, and the More sheet. On taller screens the tray shows a short hint under the keys.

### Compact view (all unreviewed)

List of parsed candidates and unmatched (“Unsupported”) alerts.

- **Right swipe** or **Approve** reviews a parsed row.
- **Left swipe** rejects a parsed row, or dismisses an unmatched alert. The reveal uses `c_swipe_approve` / `c_swipe_discard` with `c_text_on_accent` labels. A compact toast **Undo** restores it; swipe or tap the message to dismiss. Night approve is `p_green_500`; night discard is `p_red_300` so the label stays at least 4.5:1.
- Parsed rows show **Approve / Edit / Discard**. Unmatched rows show **Teach** and **Remove**. Teach saves a local template and files this alert as a candidate. Remove dismisses the alert. Possible-duplicate rows keep the chip until approval; approval clears the flag. Approve, Edit, and bulk approve ask for a missing credit-card limit before those rows are filed. The hint names that card from the account record (display name, else last digits). A capture whose card was deleted is linked to that same row again. Once **Save** is tapped the deferred bulk rows survive a rotation or recreation of the Inbox; they are dropped only when the limit prompt is dismissed without saving. A stored limit above ₹0 keeps the card approved, so Accounts does not show **Needs approval** again.
- The compact “unsupported stay as raw text” hint shows only when unmatched alerts exist.
- Long-press enters selection; **Approve selected** bulk-approves parsed rows (unmatched in the selection are skipped). Undo unapproves all successes.
- Filter icon reveals **quick chips**: Supported, Today, This month, More, and Clear when a filter is active. **More** opens a sheet with All / Supported / Unsupported, Any time / Today / 7 days / This month / custom range, and accounts in the current inbox. Close sits in the sheet header (not under the bottom nav). A one-line hint under the quick chips reads **Supported shows parsed alerts only; Today and This month follow India time (IST).** Date windows (Today / 7 days / This month) and the empty **See {month}** label use IST (`StatementLineMatcher.IST`). Custom ranges keep the picker's UTC day boundaries. Filters apply to both views. Compact meta uses the parsed spend date when the body had `on <date>`; it omits channel `UNKNOWN` and does not prefix “Account guess:”.
- Overflow still has **Clear inbox** (dismiss all, no undo), **Export CSV**, and **Import CSV**. Import asks to merge a Ftracker ledger export, skips ids already on the phone, and stays available when Inbox is empty.

TalkBack: card review has Approve and Discard actions plus the buttons; compact keeps row action buttons so swipe is not the only path.

Device UI checks (ADB uiautomator; notification access and a debug install): [`inbox_review_e2e.sh`](./inbox_review_e2e.sh). Home totals: `THEME=light` or `THEME=dark` [`home_totals_e2e.sh`](./home_totals_e2e.sh) reads `periodSpendAmount`, approves a known amount, checks Undo, and checks that discard or a possible duplicate does not change the total.

## Cash and parser-miss spends

Those are not Inbox work. Home **Add a spend** opens the same sheet as Edit, with refund / cashback / repayment chips hidden, and types a reviewed ledger row (`TransactionInboxRepository.createManual`, synthetic `manual.entry` alert). It never appears in the card queue. Sync clients can `POST /api/v1/transactions` (see [`local_sync.md`](./local_sync.md)). Approved spends (notification or manual) show on Home **This month**: search merchant or category, tap a row to recategorize. A row with no parsed amount says **Unparsed amount**. The hero uses the same `nowEpochMs` as period spend, shows pace and per-day figures in whole rupees, and stays off the welcome / all-clear / Needs you states until that spend has loaded. Prior months stay on the dashboard Ledger.

## Categories

Catalog table: `ledger_categories` (Room v15; v15 added the nullable `emoji` column). Emoji is null or one grapheme (at most 16 UTF-16 chars); built-ins always have null. Seeded with the built-in ids (`dining`, `groceries`, `transport`, `shopping`, `bills`, `health`, `entertainment`, `transfer`, `income`, `other`, `refund`, `cashback`, `repayment`). `onOpen` `INSERT OR IGNORE`s that list so existing databases pick up new ids. Users can add, rename, and delete. Deleting a catalog row does not rewrite transactions; orphan `categoryId` values still display.

Refund, cashback, repayment, and bill-payment alerts are classified at capture (`MoneyInSignals.classify`): they get a tag + category and are auto-approved (skip the card queue) unless flagged as a possible duplicate. Cashback and repayment alerts with no card or account digits stay in the card queue, already tagged and categorized, so they can be checked against the right account. Statement-generated alerts create a `card_statements` row and dismiss the source alert. Other merchant spends stay in Inbox unless familiar auto-file applies (below).

Add is find-or-create: an exact label match (ignore case) selects the existing row instead of inserting a duplicate slug. If that row is custom, an emoji the user explicitly picked (and that differs) replaces its emoji; the dialog's auto-suggested emoji never does, and built-ins never take one. A rejected emoji shows the “Use one emoji” toast. Phone CRUD: `CategoryStore`. Sync: `GET` / `PUT /api/v1/categories` (replace-all, max 64; a `PUT` row without `emoji` keeps the stored emoji). Dashboard pickers use the synced catalog; older APKs without the route fall back to the built-in list. See [`local_sync.md`](./local_sync.md).

## Familiar auto-file

Settings → Spending has **Auto-file familiar spends** (on by default; `ftracker_prefs` / `inbox_auto_file_familiar`). When it is on, a new debit can skip Inbox after you have already approved the same payee and category on this phone.

Auto-file runs only when all of these hold: parser confidence at least 70%, not a possible duplicate, not an own-transfer proposal, counterparty is not an own account, a budgetable category is already known (counterparty default, or a merchant rule), at least one prior reviewed debit with that category, and a credit card already has a saved limit. The filed row is tagged `auto_filed`, learned like a manual approve, and listed on Home with **Auto-filed**. First-time merchants, low-confidence parses, duplicates, transfers, and cards without a limit stay in Inbox. Turning the setting off keeps every merchant debit in Inbox.

Undo is Home tap-to-edit (recategorize) or delete with undo. Unapprove still exists on the repository if a later screen exposes it; returning a row to Inbox clears the `auto_filed` tag.

## What approve / reject / dismiss do

Unchanged Room semantics:

| Action | Effect | Undo |
| --- | --- | --- |
| Approve | `isReviewed = 1`; may set `categoryId`; may approve the linked account | `unapprove` |
| Reject | tombstone txn + dismiss source alert | `unreject` |
| Dismiss | hide the alert (`dismissedAtEpochMs`) | `undismiss` |

Unsupported alerts cannot be approved until Teach files a candidate.

## Account prompt, own-transfer proposals and pickers (P-A2, P-A4, P-P1)

- A candidate with a vague card instrument and no assigned account shows **Which account is this?**. Pick a saved account (ordered by usage, filtered by the digits) or create one and choose its type. "Remember" saves a user issuer alias so the next alert with those digits resolves.
- A debit alert naming a second own account (`& Acct XX468 credited`) is proposed as a transfer (`transferCounterpartyAccountId` set). It stays in Inbox, never auto-approves, and becomes a TRANSFER only when you approve.
- Account and merchant pickers list saved data ordered by usage count, then most recent use, then name, with type-to-filter (merchants also accept a new typed name).
- Card detail has an **Identifiers** screen: last digits are derived, issuer aliases can be added, deleted and restored.
