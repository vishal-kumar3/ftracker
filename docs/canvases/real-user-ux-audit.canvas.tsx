import {
  Callout,
  Card,
  CardBody,
  CardHeader,
  Code,
  CollapsibleSection,
  Divider,
  Grid,
  H1,
  H2,
  H3,
  Pill,
  Row,
  Stack,
  Stat,
  Table,
  Text,
  UsageBar,
  useHostTheme,
} from "cursor/canvas";

const SOURCE =
  "ADB session on moto g96 5G · Ftracker Dev · 14 Aug 2026";

function SeverityStrip() {
  return (
    <Grid columns={4} gap={16}>
      <Stat value="0" label="Blocker" tone="success" />
      <Stat value="0" label="High" tone="success" />
      <Stat value="1" label="Medium" tone="info" />
      <Stat value="2" label="Low" />
    </Grid>
  );
}

function WorstIssue({
  title,
  screen,
  expected,
  got,
  why,
}: {
  title: string;
  screen: string;
  expected: string;
  got: string;
  why: string;
}) {
  const theme = useHostTheme();
  return (
    <Card>
      <CardHeader trailing={<Pill size="sm">Blocker / high</Pill>}>
        {title}
      </CardHeader>
      <CardBody>
        <Stack gap={8}>
          <Text size="small" tone="secondary">
            {screen}
          </Text>
          <Text>
            <Text as="span" weight="semibold">
              Did:{" "}
            </Text>
            {expected}
          </Text>
          <Text>
            <Text as="span" weight="semibold">
              Got:{" "}
            </Text>
            {got}
          </Text>
          <Text
            size="small"
            style={{ color: theme.text.secondary, margin: 0 }}
          >
            {why}
          </Text>
        </Stack>
      </CardBody>
    </Card>
  );
}

export default function RealUserUxAudit() {
  return (
    <Stack gap={28}>
      <Stack gap={8}>
        <H1>Real-user phone UX audit</H1>
        <Text tone="secondary" size="small">
          {SOURCE}. Walked Ftracker Dev as someone tracking INR UPI and credit
          cards. No product code changed. Fixtures via documented ADB posts
          (redacted). Daily Ftracker was already installed beside Dev.
        </Text>
      </Stack>

      <Callout tone="warning" title="Redesign: walked on a device except first run">
        Part 2 walked duplicates, Inbox swipes and empty states, the could-not-read card (also at
        360dp and 200% text), Add/Edit, merchants, part payment, bank detail and the CSV import
        receipt on a phone. First run and TalkBack are untested. The walk below is from the
        pre-redesign build, so re-check a finding before trusting it.
      </Callout>

      <Callout tone="info" title="Phone-only daily use still has sharp edges">
        Accounts Mark paid has toast Undo, Add sits in the Cards header, and
        card detail has a back chevron plus statement min/paid. Statement import
        and older-ledger browsing still live on the dashboard. S12 adds Month
        tabs for comparisons, budgets, and the spend bridge; this code change
        has not been validated on a device.
      </Callout>

      <H2>31 Dec walkthrough follow-up</H2>
      <Text>
        A second pass on 31 Dec found navigation, self-transfer and account-total problems
        (docs/reviews/phone-ux-review-2026-12-31.md). Fixed and re-checked on the device: Home tab, full-width card
        swipe, own-transfer detection, learning and one-tap action, hidden Undo toast, Money in / card bills
        totals, light-theme month total, Move money From/To. The issue table below is from the 14 Aug session.
      </Text>

      <H2>Session facts</H2>
      <Table
        headers={["Fact", "Value"]}
        columnAlign={["left", "left"]}
        rows={[
          ["Device", "moto g96 5G · Android 16 · 1080×2400 @ 400dpi · dark mode"],
          ["App", "Ftracker Dev 0.1.0 (com.ftracker.mobile.debug), installed this session"],
          ["Also on device", "Daily Ftracker (com.ftracker.mobile) — both listeners ended enabled"],
          [
            "Screens",
            "Home empty + with data; Inbox card/compact/filters/overflow/export/clear/edit; Accounts + due timeline + add/edit; Card detail + mark paid; Settings; Sync start/stop; Settings → Budgets / Merchant rules",
          ],
          [
            "Data injected",
            "HDFC UPI + near-dup, HDFC CC, Axis UPI, SBI UPI, salary credit, refund, cashback, HDFC statement, Kotak bill. Promo/sale gated out.",
          ],
          ["Dashboard in APK", "Yes — GET / returned 200 HTML while Sync was on"],
          ["Method", "uiautomator dump + screencap; taps recorded; PIN/raw bodies not copied here"],
        ]}
      />
      <Text size="small" tone="tertiary">
        Source: {SOURCE}
      </Text>

      <H2>Severity</H2>
      <SeverityStrip />
      <Text size="small" tone="secondary">
        0 blocker · 0 high · 1 medium · 2 low. Taste called out separately
        from bugs. Counts are unique remaining issues, not screenshot repeats.
        Mark-paid undo, header Add, card-detail chrome, and credit-card limit
        required shipped 14 Aug 2026. The remaining medium is dashboard-only
        statement import / prior-month ledger.
      </Text>

      <H2>Journey scorecard</H2>
      <Text tone="secondary">
        Scores are 1–10 for a daily INR user on the phone alone. Higher is
        smoother. Friction bar below is (10 − score) per job.
      </Text>
      <UsageBar
        total={50}
        topLeftLabel="Friction remaining across five jobs"
        topRightLabel="14 / 50  (sum of 10 − score)"
        segments={[
          { id: "capture", value: 4, color: "yellow" },
          { id: "review", value: 2, color: "yellow" },
          { id: "spend", value: 3, color: "yellow" },
          { id: "cards", value: 2, color: "yellow" },
          { id: "export", value: 3, color: "yellow" },
        ]}
      />
      <Table
        headers={["Job", "Score", "What I did", "What I got"]}
        columnAlign={["left", "right", "left", "left"]}
        rowTone={["warning", "info", "info", "info", "info"]}
        rows={[
          [
            "A spend just happened — did it land?",
            "6/10",
            "Posted HDFC UPI / CC / Axis / SBI fixtures with Inbox open",
            "Badge went to 6. Home Recent stayed empty until I approved (account gate). ADB 14 Aug recheck: healthy capture card gone. PR #51: if access is already enabled externally, Home silently records the trust step instead of showing a misleading permission ask; the explicit Enable capture flow still shows the rationale before opening Settings.",
          ],
          [
            "Approve / categorize",
            "8/10",
            "Card queue: Groceries + Approve on BigBasket; later compact Discard",
            "ADB 14 Aug: Swiggy card date 15/04/26 from on 15-APR; no Confidence 95%; no Refund/Cashback/Repayment chips; filter Close in header above the nav. Edit still save-and-approve. ADB 20 Dec: Edit is a sheet with category chips and More for extras.",
          ],
          [
            "What’s my spend this period?",
            "7/10",
            "Opened Home; searched KIRANA; tapped the kirana row and saved Groceries",
            "Hero ₹75. This month lists the reviewed kirana debit. Search miss shows an empty state. Recategorize stuck Groceries on the row. Settings → Budgets / Merchant rules edit Room. Rules now use a list + add/edit sheet; the editor counts matching unreviewed Inbox items with MerchantRuleMatcher (layout compiled, not device-validated). That run had no prior-month ledger browse. S12 code adds Month tabs for period comparisons, budgets, and Adds up; not device-validated. ADB 20 Dec UI pass: Needs you first, comparison causes collapsed, Add a spend / tap-to-edit open a sheet.",
          ],
          [
            "When is the card due / how much available?",
            "8/10",
            "Accounts + HDFC ••••0384 detail + Mark paid",
            "ADB 14 Aug: list Mark paid → Statement marked paid + Undo paid. Header Add visible, no FAB. Card detail Cancel chevron; cashback row is Cashback; statements show min/paid. Credit cards require a typed limit. Card-detail MarkStatementPaid now emits the same Undo effect as the due list.",
          ],
          [
            "Export / dashboard on laptop",
            "7/10",
            "Inbox ⋮ Export CSV / Import CSV; Settings Start Sync Mode",
            "Export asks Masked or Full (Masked preselected) plus unmatched/pending options. Open dashboard and Copy PIN sit on the connection card. Prior-month ledger and PDF import still need the SPA.",
          ],
        ]}
      />
      <Text size="small" tone="tertiary">
        Source: {SOURCE}
      </Text>

      <H2>Worst three</H2>
      <Grid columns={1} gap={12}>
        <WorstIssue
          title="Statement import and prior-month ledger still need the dashboard"
          screen="Phone vs dashboard"
          expected="Import a PDF and browse older months without a laptop."
          got="PDF import is still #/import on the SPA. Month now has comparison periods and budget setup in code, but no older-month ledger browse; S12 has not had a device UI pass."
          why="PDF bytes stay in the browser by design. A phone-only user still needs Sync Mode for statements and history."
        />
        <WorstIssue
          title="August spend used to count the Inbox queue"
          screen="Home hero — shipped 14 Aug 2026"
          expected="₹450 approved groceries, refunds already netted, pending items clearly separate."
          got="Was ₹3,512 with pending + duplicate. PeriodSpend skips !isReviewed and possibleDuplicateOfId. The redesigned hero shows that reviewed total, pace in whole rupees, and stays blank until the first load. Still no category breakdown on the phone."
          why="The first thing you look at after a UPI ping is this hero. Counting queue items made the product feel wrong on day one — that arithmetic is fixed; still no category breakdown on the phone."
        />
        <WorstIssue
          title="“N left” counted the card you are looking at (fixed in U3, PR #42)"
          screen="Inbox card"
          expected="Remaining count is the cards after this one, and filter chips have a one-line hint."
          got="6 left with this card on screen. Supported / Today / This month / More with no helper."
          why="Low taste, not a data bug. U3 later moved Today / This month windows to IST."
        />

      <H2>Issue table</H2>
      <Table
        stickyHeader
        striped
        headers={["Sev", "Kind", "Screen", "Issue", "Evidence"]}
        columnAlign={["left", "left", "left", "left", "left"]}
        rowTone={[
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "info",
          "info",
          "info",
          "info",
          "info",
          "info",
          "info",
          "info",
          "info",
          "info",
          "neutral",
          "info",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
          "neutral",
        ]}
        rows={[
          [
            "Low",
            "Shipped",
            "Home",
            "This month is a searchable reviewed ledger",
            "HomeLedgerItems.forCurrentMonth; search merchant/category; tap → editAndApprove. ADB 14 Aug: KIRANA match/miss, Groceries on E2EKIRANAm. S12 adds comparison periods, not prior-month ledger browsing.",
          ],
          [
            "Low",
            "Shipped",
            "Home",
            "Period spend no longer includes pending + possible duplicates",
            "Was hero ₹3,512 with 5 waiting. PeriodSpend skips !isReviewed and possibleDuplicateOfId (2026-08-14 ADB: pending-only Home hides spend).",
          ],
          [
            "Low",
            "Shipped",
            "Home",
            "Cash / parser-miss spends can be typed",
            "Add a spend → createManual reviewed row (sourcePackage manual.entry). ADB 14 Aug: ₹75 kirana on Home hero + Recent. POST /api/v1/transactions exists; the web Add a spend panel uses it (spent, received or moved).",
          ],
          [
            "Low",
            "Shipped",
            "Inbox toolbar",
            "Title is Inbox and fully readable",
            "Was “Transaction in…” under HeadlineMedium + three icons. notifications_title=Inbox, Display.L on the toolbar. ADB 14 Aug 1080px: title bounds fit.",
          ],
          [
            "Low",
            "Shipped",
            "Inbox card vs compact",
            "Swipe map matches in both views",
            "Right = Approve, left = Discard/Reject. InboxSwipe.commit. Card holds off-screen until the next id; buttons and a11y actions wait. ADB 14 Aug: left → Removed from inbox, Undo, right → Moved to ledger.",
          ],
          [
            "Low",
            "Shipped",
            "Inbox card",
            "Edit is on the default queue",
            "Discard / Edit / Approve on the card. EditTransactionDialog same as compact. InboxReviewCardLayoutTest exposes editButton.",
          ],
          [
            "Low",
            "Shipped",
            "Inbox compact",
            "Parsed rows are Approve / Edit / Discard; unmatched rows show Teach and Remove",
            "ADB 22 Dec: unmatched Rail Bank row showed Teach. Teach saved SAMPLE SHOP ₹188.00 and a later SAMPLE MART alert rematched at 60% and stayed in Inbox.",
          ],
          [
            "Low",
            "Shipped",
            "Inbox compact",
            "Unsupported hint shows only when unmatched alerts exist",
            "parserMissHintText.isVisible = compact && unmatchedCount > 0.",
          ],
          [
            "Low",
            "Shipped",
            "Inbox card",
            "UPI last-digits labeled Account; duplicate chip has a next step",
            "instrumentType CREDIT_CARD/DEBIT_CARD/CARD → Card, else Account. Duplicate hint distinguishes an approved ledger twin from another pending Inbox item. No auto-merge.",
          ],
          [
            "Low",
            "Shipped",
            "Accounts / card detail",
            "Kind and statement status use human labels",
            "AccountCopy: Credit card / Bank account / Open / Paid. Alerts without last-four digits stay unknown and do not create a card.",
          ],
          [
            "Low",
            "Shipped",
            "Accounts",
            "Unapproved cards show dues; tap opens Approve without bps",
            "DueTimeline includes unapproved. AccountMetrics still computes outstanding. Approve hides rewardBpsLayout. Mark paid stays approved-only.",
          ],
          [
            "Low",
            "Shipped",
            "Global",
            "Feedback toasts sit above the bottom nav and can be dismissed",
            "showAnchoredSnackbar now shows the activity ToastView above the bottom nav. Inbox keeps a fragment toast 8dp above the action row. Swipe or tap the message dismisses; Undo stays a separate action. ADB 20 Dec: Inbox Approve, swipe toast, Approve next card; Home delete Undo; Accounts Mark paid Undo paid.",
          ],
          [
            "Low",
            "Shipped",
            "Settings / Sync",
            "Open dashboard, Copy PIN, and plain Sync copy",
            "Connection card: Open dashboard, Copy PIN, Copy URL. Privacy copy drops HTTP server / Room. Stop Sync hides while off.",
          ],
          [
            "Low",
            "Shipped",
            "Inbox overflow",
            "Export CSV asks Masked or Full, with unmatched and pending options",
            "dialog_export_csv.xml. P-X1 / PR #59. Suggested filename uses Asia/Kolkata. csv_export.md matches.",
          ],
          [
            "Low",
            "Shipped",
            "Settings",
            "Budgets and merchant rules can be set on the phone",
            "Settings → Budgets / Merchant rules. replaceBudgets / replaceRules. isBudgetable excludes income/transfer/refund/cashback/repayment. Rules use the Organise list/editor frames and count matching unreviewed Inbox items with MerchantRuleMatcher. BudgetsRulesLayoutTest compiles; not device-validated.",
          ],
          [
            "Medium",
            "Gap",
            "Phone vs dashboard",
            "Statement import and prior-month ledger still live only on the dashboard",
            "PDF import is #/import on the SPA; older-ledger browsing is still unavailable on phone. S12 adds Month comparisons, budgets, and Adds up in code (not device-validated). Budget caps and merchant rules remain reachable in Settings.",
          ],
          [
            "Low",
            "Shipped",
            "Home first run",
            "One Turn on capture CTA; empty Needs review / dues cards hidden",
            "pendingCard/duesCard gone when empty. Empty-state action hidden. ADB 14 Aug: capture-on Home has zero Turn on capture; no Inbox is clear / No open statement dues.",
          ],
          [
            "Low",
            "Shipped",
            "Home / Inbox",
            "Privacy rationale if listener already granted; Inbox uses capture heartbeat",
            "CaptureHeartbeat.listener_trust_seen. Granted-already Home shows rationale once (Continue marks seen). Inbox paused copy matches Home. Settings Notification access shows the same rationale first.",
          ],
          [
            "Low",
            "Shipped",
            "Inbox card",
            "Confidence only when Medium or Low; identifier and why line on the card",
            "ADB 21 Dec: High HDFC UPI card showed Payee asha.test@okaxis and Ref UTR 600000001357, no Medium chip. Digitless SAMPLE TEA card showed Medium confidence and a Why medium? line from parseReasons. Money-in chips stay off a grocery.",
          ],
          [
            "Low",
            "Shipped",
            "Home / Inbox",
            "Inbox date prefers body on-DATE (IST start of day)",
            "HDFC UPI on 15-APR posted 14 Aug: Inbox dateTime 15/04/26 12:00am. Date filters still use notification postTime. RegexTransactionParserTest.",
          ],
          [
            "Low",
            "Shipped",
            "Card detail",
            "Cashback falls back to category; statements list date/total/min/paid; back chevron",
            "ADB 14 Aug HDFC ••••0384: merchant Cashback not —. A row with no merchant or category uses Card repayment, Money in, or Spend (HomeUiModels.kindTitleRes), and Home prefers the account name before that. statementMeta total ₹8,900 min ₹890 paid ₹8,900. Toolbar Cancel chevron pops Accounts.",
          ],
          [
            "Low",
            "Shipped",
            "Edit transaction",
            "Amount first; category chips; extras behind More; pinned Save",
            "EditTransactionDialog is a bottom sheet. Add a spend hides refund/cashback/repayment chips. Channel labels are UPI / Card / Unknown. ADB 20 Dec synthetic Test Tea ₹10 Dining: sheet Save → Home hero ₹260 and Added to ledger.",
          ],
          [
            "Low",
            "Shipped",
            "Add / edit account",
            "Add/Edit are sheets with type chips; credit limit only on Credit card",
            "ADB 20 Dec: Add account sheet, Debit hides limit. Accounts Edit has no statement day (that path does not save it). Card-detail Edit still shows statement day. Limit required on CREDIT_CARD. Approve stays an AlertDialog.",
          ],
          [
            "Low",
            "Shipped",
            "Accounts list Mark paid",
            "Mark paid on the due list has toast Undo",
            "ADB 20 Dec synthetic SBI ••••6402: Statement marked paid + Undo paid. Swipe dismissed the toast. Paid-group Undo paid button kept. Card-detail ViewModel now handles UndoMarkPaid and emits StatementMarkedPaid; code-tested, not device-validated.",
          ],
          [
            "Low",
            "Shipped",
            "Settings",
            "Due reminders default off; permission prompt is on the Settings toggle",
            "ReminderPreferences default false. ADB 14 Aug: switch checked=false; Accounts empty has no Allow due-date reminders dialog.",
          ],
          [
            "Low",
            "Shipped",
            "Capture reliability",
            "Home detects a dropped listener; Settings opens system screens",
            "CaptureHeartbeat onListenerConnected/Disconnected. Paused copy when access is on but disconnected. Notification access + battery optimization buttons. No “tap Refresh on the dashboard”.",
          ],
          [
            "Low",
            "Shipped",
            "Filters More sheet",
            "Close sits in the sheet header above the bottom nav",
            "ADB 14 Aug: filterCloseButton bounds [800,1190]–[1020,1310]; nav starts 2140. inbox_filter_close label Close.",
          ],
          [
            "Low",
            "Shipped",
            "Home",
            "Healthy capture card is hidden; month label still English",
            "captureStatusCard visible only when off or paused. ADB 14 Aug capture-on Home: card absent. Locale.ROOT month name remains.",
          ],
          [
            "Low",
            "Shipped",
            "Export filename",
            "Suggested CSV name uses Asia/Kolkata",
            "NotificationsFragment.createExportFileName: LocalDate.now(ZoneId.of(\"Asia/Kolkata\")). csv_export.md matches. CSV column timestamps stay UTC.",
          ],
          [
            "Low",
            "Shipped",
            "Inbox",
            "“N left” counts cards after the current card; quick filters identify review readiness",
            "U3 (PR #42) fixed the count and IST windows. S8 adds All / Ready / Not sure / Unread counts, parse/date/account filters with Clear, and bulk discard with Undo. Unit tests and Android-test compilation pass; not checked on a device.",
          ],
          [
            "Low",
            "Shipped",
            "Compact rows",
            "Compact meta omits UNKNOWN channel and Account guess prefix",
            "formatMeta skips TransactionChannel.UNKNOWN. Account line is name/mask only. Date uses occurredAt when the body had on-DATE.",
          ],
          [
            "Low",
            "Shipped",
            "Settings",
            "Stop Sync hides while off",
            "stopSyncButton.isVisible = isStopEnabled. Discovery name Ftracker remains; browsers cannot use mDNS.",
          ],
          [
            "Low",
            "Taste",
            "Display math",
            "MoneyFormats divides paise with Double for display only",
            "Storage stays Long paise. Display uses / 100.0. Fine for INR rupees; not a user-visible float in this session.",
          ],
          [
            "Low",
            "Shipped",
            "Home",
            "Needs you first; comparison causes collapsed; FAB no longer covers This month",
            "ADB 20 Dec synthetic TestCard + Chai stall / Test Tea: Needs you, collapsed “Tap to see what moved”, expand shows Dining +₹250. Scroll inset keeps This month rows above Add a spend.",
          ],
          [
            "Low",
            "Shipped",
            "Settings",
            "Capture, Spending, Laptop, and App are grouped list rows",
            "ADB 20 Dec: privacy banner, Notification access / Battery, Budgets / Merchant rules / Auto-file familiar spends, Sync Mode, due reminders, Appearance. Budgets opens from the Spending row.",
          ],
        ]}
      />
      <Text size="small" tone="tertiary">
        Source: {SOURCE}
      </Text>

      <H2>Empty states and first run</H2>
      <Table
        headers={["Screen", "Empty copy", "Verdict"]}
        rows={[
          [
            "Home, capture off",
            "Turn on capture to start tracking. One capture-card CTA. Empty Needs review / dues hidden.",
            "Shipped 14 Aug. Privacy rationale still shows once if OEM already granted the listener.",
          ],
          [
            "Home, capture on, no spends",
            "All clear for now. No recent activity. When banks notify you, alerts show up here.",
            "Good. After data, Recent still is not “your ledger.”",
          ],
          [
            "Inbox empty",
            "No alerts yet. Waiting for finance alerts from your banks and UPI apps.",
            "Clear. Compact/Filters/overflow remain. Title still truncates. Export is offered on an empty inbox.",
          ],
          [
            "Inbox card, only unmatched",
            "No parsed payments to review + Open compact view (from resources; not hit this session — promos never stored).",
            "Gate is working. Compact hint now shows only when unmatched alerts exist.",
          ],
          [
            "Accounts empty",
            "Add a card, or wait for finance alerts that include card or account digits. Empty-state button; header Add when the list is non-empty.",
            "Correct. No FAB over the list.",
          ],
        ]}
      />

      <H2>What is actually good</H2>
      <Grid columns={2} gap={16}>
        <Card>
          <CardHeader>Money and tone</CardHeader>
          <CardBody>
            <Text>
              Amounts used ₹ with grouping (₹3,512.00, −₹450.00, +₹25,000.00).
              Expense is minus + red; income is plus + green — color is not the
              only signal. Last-4 is masked ••••1234. Mark paid copy on the due
              list tells you Ftracker does not pay banks.
            </Text>
          </CardBody>
        </Card>
        <Card>
          <CardHeader>Inbox mechanics</CardHeader>
          <CardBody>
            <Text>
              Card queue with remaining count and a badge is the right shape.
              Groceries + Approve moved BigBasket with toast Undo. Compact
              Reject also Undid. Refund ₹499 and cashback ₹50 skipped the queue
              (auto-approve). Promo and sale posts did not become rows. Filter
              sheet has All/Supported/Unsupported, date chips, and per-account
              chips.
            </Text>
          </CardBody>
        </Card>
        <Card>
          <CardHeader>Dues and Sync bones</CardHeader>
          <CardBody>
            <Text>
              Overdue grouping, min due, and Mark paid → “No open statement”
              plus Undo paid on card detail all worked. Sync started after a
              clear notification rationale; device curl /api/v1/health returned
              ok; packaged dashboard HTML 200. Export warns that CSV is
              plaintext. Clear inbox asks for confirm. allowBackup stays off.
            </Text>
          </CardBody>
        </Card>
        <Card>
          <CardHeader>Attention routing</CardHeader>
          <CardBody>
            <Text>
              Home headline switched from capture-off to “Review waiting
              transactions.” Review inbox and Open accounts are real jumps.
              Inbox badge matched the waiting count (6 → 5 → 4). TalkBack on
              some actions exists (Open HDFC card details, Compact view,
              Filters).
            </Text>
          </CardBody>
        </Card>
      </Grid>

      <H2>Flows I could not fully test</H2>
      <Table
        headers={["Flow", "Why not"]}
        rows={[
          [
            "In-app privacy rationale → system notification-listener settings",
            "This moto enabled Ftracker Dev’s listener when the APK installed beside daily Ftracker. Home first paint still said capture off.",
          ],
          [
            "Real bank/UPI app alerts (not shell fixtures)",
            "Used documented ADB posts. Merchant noise and last-4 misses still showed (SBI UPI Card: —, Axis BANK · —).",
          ],
          [
            "Laptop dashboard connect (PIN in the browser)",
            "Started and stopped Sync. Did not type the PIN into Vite or a desktop browser. PIN never recorded here. Same-origin SPA is packaged.",
          ],
          [
            "Statement PDF import, budgets, merchant rules",
            "Historical walkthrough before S12: budgets / merchant rules were in Settings, and no budget comparison appeared (no caps set). S12 later adds the Month budget editor; not device-tested. S15 rules list/editor now compiles with Inbox match counts, not device-tested.",
          ],
          [
            "CSV SAF picker, Clear inbox confirm-complete, bulk select",
            "Opened Export and Clear dialogs; cancelled. Did not write a file. Long-press selection not exercised.",
          ],
          [
            "TalkBack full pass, light theme, large font, exact-alarm settings",
            "Visual dumps in dark mode only. Reminder dialog dismissed with Not now; exact-alarm sheet did not follow.",
          ],
          [
            "Unsupported compact queue, category long-press edit (emoji grid, keyboard emoji), usage-ranked keys, custom date filter",
            "Gate dropped promo/sale. Did not long-press chips. More sheet opened; Custom dates not picked.",
          ],
        ]}
      />

      <Divider />

      <H3>Flow notes (what I tapped)</H3>
      <CollapsibleSection title="Home" defaultOpen>
        <Stack gap={8}>
          <Text>
            Launch → Home. First paint: capture off, two Turn on capture
            buttons, empty review/dues. After fixtures + one approve: headline
            “Review waiting transactions”, August spend ₹3,512.00, 5 waiting,
            “1 statement overdue or due soon”, Next HDFC ••••1234 ₹45,000 by 28
            Mar 2026 (already overdue). Recent: BigBasket approved, HDFCBK
            +₹50, Amazon +₹499 clipped. Capture is on still shown. Inbox
            TalkBack: “5 new notifications”. ADB 20 Dec UI pass: Needs you,
            collapsed comparison, Card cycles, This month; Add a spend sheet
            saved synthetic Test Tea ₹10 Dining.
          </Text>
        </Stack>
      </CollapsibleSection>
      <CollapsibleSection title="Inbox card and compact" count={6}>
        <Stack gap={8}>
          <Text>
            Default card: −₹450 BigBasket, Possible duplicate, 6 left,
            Confidence 95%, Account and Card same last-4. Show alert expands
            (package + body; not repeated here). Groceries chip, Approve →
            “Moved to ledger” on the nav. Next card SBI Zomato −₹500, Card: —.
            Compact: parser-miss hint, Account guess, Approve/Edit/Reject/Remove
            cramped. Edit sheet: amount, merchant, category chips, Paid with;
            More holds type/channel. Save and approve. Reject Zomato → “Removed
            from inbox” + Undo.
          </Text>
        </Stack>
      </CollapsibleSection>
      <CollapsibleSection title="Accounts and card detail">
        <Stack gap={8}>
          <Text>
            Accounts opened onto “Allow due-date reminders?” — Not now. Due
            timeline Overdue HDFC ₹45,000 Min ₹4,500 · open. Cards: several
            Needs approval including digit-less Axis/SBI. Scrolled to HDFC
            ••••1234 (auto-approved with the UPI spend; kind CREDIT_CARD because
            the statement merged). FAB overlapped Edit. Card detail: big
            ₹45,000 unlabeled as outstanding, CREDIT_CARD subtitle, activity
            with dash merchant and duplicate BigBasket. Mark paid → No open
            statement + Undo paid. Edit card settings sheet: identity facts,
            type chips, bps, statement day, Archived; no Delete on this path.
            Accounts Edit sheet has Delete and hides statement day.
          </Text>
        </Stack>
      </CollapsibleSection>
      <CollapsibleSection title="Settings and Sync Mode">
        <Stack gap={8}>
          <Text>
            Grouped rows: Capture, Spending (Budgets / Merchant rules), Laptop
            Sync Mode, App reminders and Appearance. Due reminders default off.
            Start Sync
            → in-app notification rationale → system “Allow Ftracker Dev to
            send you notifications?” → Connection card with Temporary PIN
            (large), Fallback URL on LAN, Copy URL, Discovery name Ftracker.
            Device curl health ok; GET / dashboard HTML 200. Stop Sync returned
            to off. Daily listener restored after the fixture window.
          </Text>
        </Stack>
      </CollapsibleSection>

      <CollapsibleSection title="Parser on-device check (S9 · 9 Dec 2026)" count={3}>
        <Stack gap={8}>
          <Text size="small" tone="secondary">
            Emulator ft35lite (API 35 ATD, -accel off), main @ d88dd12, synthetic
            alerts only. Gmail cases came from a stand-in app installed as
            com.google.android.gm (adb cannot post a group summary). Checked in
            the Room DB and uiautomator dumps.
          </Text>
          <Table
            headers={["Case", "Expected", "Result"]}
            rows={[
              [
                "Gmail re-post: one HDFC card e-mail under two keys, 0.5 s apart",
                "One alert, one candidate",
                "Pass: 1 captured_alerts row, 1 transaction (both notifications active)",
              ],
              [
                "Gmail group summary, 2 lines, no single e-mail showing",
                "Two candidates",
                "Pass: 2 alerts (summary key #line0), slice ₹60 and ₹145 TEST CAFE",
              ],
              [
                "HDFC card spend, then statement ₹1,234 due 28 Dec, then bank SMS Online Payment ₹1,234 Ref# for the same card",
                "Statement marked paid",
                "Pass: statement PAID, paid ₹1,234, one statement_payments link, repayment row tagged repayment with Ref. Accounts shows Paid",
              ],
            ]}
          />
          <Text>
            Notes: a summary is skipped while any single e-mail of the group is
            still showing (by design), so a test must clear the group first.
            A statement paid by a captured repayment uses Mark unpaid
            (PR #52). A hand mark-paid still uses Undo paid. If notification
            access is already granted, Home records the trust step instead of
            showing the Allow notification access sheet (PR #51).
          </Text>
        </Stack>
      </CollapsibleSection>

      <CollapsibleSection title="31 Dec 2026 review fixes">
        <Stack gap={8}>
          <Text tone="secondary">
            Debug build on moto g96, synthetic alerts only.
          </Text>
          <Table
            headers={["Issue", "Result"]}
            rows={[
              ["-P promo counted as money in", "Fixed: not captured"],
              ["SBI card spend said UPI", "Fixed: Spent by card"],
              ["ICICI NEFT and Axis UPI unparsed", "Fixed, from synthetic samples; check against real alerts"],
              ["Hindi and USD alerts dropped", "Now kept under Needs teaching; USD cannot be taught"],
              ["All caught up hid unparsed alerts; counts disagreed", "Fixed: unparsed card follows; header shows to check and to teach"],
              ["Bank message link clipped", "Fixed on the medium-confidence card at default font size"],
              ["Teach Parser button under 3-button nav", "Fixed. First run uses the same inset call, not checked on device"],
              ["Placeholder icon, blank bank marks, bright dark-mode card, hidden Settings", "Fixed"],
            ]}
          />
        </Stack>
      </CollapsibleSection>

      <Callout tone="info" title="Bug vs taste">
        Mark-paid undo, header Add, card-detail chrome, and credit-card limit
        required shipped 14 Aug. Remaining medium: statement import and
        prior-month ledger still need the dashboard.
      </Callout>
    </Stack>
  );
}
