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
      <Stat value="11" label="Medium" tone="info" />
      <Stat value="7" label="Low" />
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

      <Callout tone="info" title="Phone-only daily use still has sharp edges">
        Inbox card has Edit; compact is Approve / Edit / Discard. Accounts use
        human labels and show dues before approval. Snackbars sit above the nav.
        Sync has Open dashboard and Copy PIN. Export is Export / Cancel plus a
        checkbox. Settings has Budgets, Merchant rules, and buttons for
        notification access and battery optimization. Statement import and
        prior months still live on the dashboard.
      </Callout>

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
        0 blocker · 0 high · 11 medium · 7 low. Taste called out separately
        from bugs. Counts are unique issues, not screenshot repeats. Period
        spend, Add a spend, Home this-month ledger, Inbox chrome, account copy,
        unapproved dues, anchored snackbars, Open dashboard / Copy PIN, export
        checkbox, phone Budgets / Merchant rules, and capture heartbeat CTAs
        shipped 14 Aug 2026.
      </Text>

      <H2>Journey scorecard</H2>
      <Text tone="secondary">
        Scores are 1–10 for a daily INR user on the phone alone. Higher is
        smoother. Friction bar below is (10 − score) per job.
      </Text>
      <UsageBar
        total={50}
        topLeftLabel="Friction remaining across five jobs"
        topRightLabel="16 / 50  (sum of 10 − score)"
        segments={[
          { id: "capture", value: 4, color: "yellow" },
          { id: "review", value: 3, color: "yellow" },
          { id: "spend", value: 3, color: "yellow" },
          { id: "cards", value: 3, color: "yellow" },
          { id: "export", value: 3, color: "yellow" },
          { id: "export", value: 7, color: "red" },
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
            "Badge went to 6. Home Recent stayed empty until I approved (account gate). Capture flipped on after install without the privacy dialog.",
          ],
          [
            "Approve / categorize",
            "7/10",
            "Card queue: Groceries + Approve on BigBasket; later compact Discard",
            "Edit is on the default card. Compact parsed rows are Approve / Edit / Discard; unmatched is Remove only. Duplicate chip explains approve vs discard. Right swipe approves, left discards.",
          ],
          [
            "What’s my spend this period?",
            "7/10",
            "Opened Home; searched KIRANA; tapped the kirana row and saved Groceries",
            "Hero ₹75. This month lists the reviewed kirana debit. Search miss shows an empty state. Recategorize stuck Groceries on the row. Settings → Budgets / Merchant rules edit Room. Prior months still need the dashboard.",
          ],
          [
            "When is the card due / how much available?",
            "7/10",
            "Accounts + HDFC ••••1234 detail + Mark paid",
            "Kind/status copy is Credit card / Open. Unapproved dues show; tap opens Approve (name + optional limit, no bps). Available/utilization still need a typed limit. FAB can cover the approved row.",
          ],
          [
            "Export / dashboard on laptop",
            "7/10",
            "Inbox ⋮ Export CSV; Settings Start Sync Mode",
            "Export is Export / Cancel plus an unmatched-alerts checkbox. Open dashboard and Copy PIN sit on the connection card. Prior-month ledger and PDF import still need the SPA.",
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
          got="Settings can set Groceries caps and merchant rules. PDF import is still #/import on the SPA. Home This month is current calendar month only."
          why="PDF bytes stay in the browser by design. A phone-only user still needs Sync Mode for statements and history."
        />
        <WorstIssue
          title="August spend used to count the Inbox queue"
          screen="Home hero — shipped 14 Aug 2026"
          expected="₹450 approved groceries, refunds already netted, pending items clearly separate."
          got="Was ₹3,512 with pending + duplicate. PeriodSpend now skips !isReviewed and possibleDuplicateOfId. Pending-only Home hides the spend figure (ADB recheck)."
          why="The first thing you look at after a UPI ping is this hero. Counting queue items made the product feel wrong on day one — that arithmetic is fixed; still no category breakdown on the phone."
        />
        <WorstIssue
          title="Two Turn on capture CTAs on first Home"
          screen="Home first run"
          expected="One capture CTA, then spend and dues when they exist."
          got="Capture-off Home: two identical buttons plus “Inbox is clear” and “No open statement dues” with no action."
          why="First run still looks like a settings dump instead of a 5-second check."
        />
      </Grid>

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
        ]}
        rows={[
          [
            "Low",
            "Shipped",
            "Home",
            "This month is a searchable reviewed ledger",
            "HomeLedgerItems.forCurrentMonth; search merchant/category; tap → editAndApprove. ADB 14 Aug: KIRANA match/miss, Groceries on E2EKIRANAm. Prior months still dashboard.",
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
            "Add a spend → createManual reviewed row (sourcePackage manual.entry). ADB 14 Aug: ₹75 kirana on Home hero + Recent. POST /api/v1/transactions exists; dashboard has no add-row UI.",
          ],
          [
            "Low",
            "Shipped",
            "Inbox toolbar",
            "Title is Inbox and fully readable",
            "Was “Transaction in…” under HeadlineMedium + three icons. notifications_title=Inbox, TitleLarge toolbar. ADB 14 Aug 1080px: title bounds fit, screencap shows Inbox.",
          ],
          [
            "Low",
            "Shipped",
            "Inbox card vs compact",
            "Swipe map matches in both views",
            "Right = Approve, left = Discard/Reject. InboxSwipe.commit. ADB 14 Aug: left → Removed from inbox, Undo, right → Moved to ledger.",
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
            "Parsed rows are Approve / Edit / Discard; unmatched is Remove only",
            "NotificationsAdapter: dismiss hidden when canReview. Reject button label is Discard. Weight layout so labels do not wrap.",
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
            "instrumentType CREDIT_CARD/DEBIT_CARD/CARD → Card, else Account. duplicateHintText: approve if new, discard if same. No auto-merge.",
          ],
          [
            "Low",
            "Shipped",
            "Accounts / card detail",
            "Kind and statement status use human labels",
            "AccountCopy: Credit card / Bank account / Open / Paid. Digit-less Axis is “AXIS” + “Bank account”, not BANK · —.",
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
            "Snackbars sit above the bottom nav",
            "showAnchoredSnackbar anchors to R.id.bottomNavigation on Home, Inbox, Accounts, card detail, and Settings.",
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
            "Export CSV is Export / Cancel plus an unmatched checkbox",
            "dialog_export_csv.xml. Suggested filename uses Asia/Kolkata. csv_export.md matches.",
          ],
          [
            "Low",
            "Shipped",
            "Settings",
            "Budgets and merchant rules can be set on the phone",
            "Settings → Budgets / Merchant rules. replaceBudgets / replaceRules. isBudgetable excludes income/transfer/refund/cashback/repayment. Layout inflate: BudgetsRulesLayoutTest.",
          ],
          [
            "Medium",
            "Gap",
            "Phone vs dashboard",
            "Statement import and prior-month ledger still live only on the dashboard",
            "PDF import is #/import on the SPA. Home This month is current calendar month only. Caps and merchant rules are Settings screens.",
          ],
          [
            "Medium",
            "Bug",
            "Home first run",
            "Two Turn on capture CTAs; dead Needs review / dues cards",
            "Capture-off Home: two identical buttons plus “Inbox is clear” and “No open statement dues” with no action.",
          ],
          [
            "Medium",
            "Bug",
            "This device",
            "Listener auto-enabled on Dev install; Home and Inbox disagreed for one paint",
            "First Home: Capture is off. Inbox immediately: “Notification access is on.” settings list then had both Dev and daily listeners. Privacy rationale never shown.",
          ],
          [
            "Medium",
            "Taste",
            "Inbox card",
            "Confidence % and Refund/Cashback/Repayment chips on a grocery",
            "“Confidence: 95%” under BigBasket. Chip grid includes Income/Refund/Repayment. Long-press to rename is undiscoverable.",
          ],
          [
            "Medium",
            "Bug",
            "Home / Inbox",
            "Timestamp is notification posted time, not the bank’s 15-APR",
            "Hero 14/08/26 10:30 am for a body that says 15-APR. All fixtures share the same clock so Recent cannot be ordered by spend time.",
          ],
          [
            "Medium",
            "Bug",
            "Card detail",
            "Cashback merchant is an em dash; statements repeat the hero",
            "Activity: “—” · CARD · +₹50.00. Statements block reprints ₹45,000 / due / open with no extra fields. No back chevron.",
          ],
          [
            "Medium",
            "Gap",
            "Edit transaction",
            "Power-user form: raw package, free-text Channel, fields below the fold",
            "Shows com.android.shell (would be a bank package in real life). Type “Expense” is typed, Channel must be UPI/CARD/UNKNOWN/…. Tags, Account, Transfer to need a scroll. Save always approves.",
          ],
          [
            "Medium",
            "Gap",
            "Add / edit account",
            "Credit limit optional; rewards in basis points; FAB overlaps list",
            "Add account dialog. FAB [+] covers HDFC ••••1234 Edit / outstanding on the scrolled list.",
          ],
          [
            "Medium",
            "Bug",
            "Accounts list Mark paid",
            "Undo exists on card detail, not on the due-timeline button",
            "Timeline Mark paid has no snackbar. Card detail: “Statement marked paid” + Undo paid. Same action, different safety.",
          ],
          [
            "Medium",
            "Gap",
            "Settings",
            "Due reminders default on; Accounts then ambushes with a permission dialog",
            "Switch was already on at first Settings visit. Opening Accounts with a due popped “Allow due-date reminders?”",
          ],
          [
            "Low",
            "Shipped",
            "Capture reliability",
            "Home detects a dropped listener; Settings opens system screens",
            "CaptureHeartbeat onListenerConnected/Disconnected. Paused copy when access is on but disconnected. Notification access + battery optimization buttons. No “tap Refresh on the dashboard”.",
          ],
          [
            "Medium",
            "Bug",
            "Filters More sheet",
            "Close sits on the system nav / bottom bar",
            "Close bounds [60,2160]–[1020,2280] vs bottom nav starting 2140. Easy to hit Accounts instead of Close.",
          ],
          [
            "Low",
            "Taste",
            "Home",
            "“Capture is on” card stays after setup; month label always English",
            "August spend uses Locale.ROOT month name. Capture card still occupies a section once the listener is on.",
          ],
          [
            "Low",
            "Bug",
            "Export filename",
            "Suggested CSV name uses UTC date",
            "Code: LocalDate.now(ZoneOffset.UTC). IST evening can be the next calendar day.",
          ],
          [
            "Low",
            "Taste",
            "Inbox",
            "“N left” includes the current card; filters unexplained",
            "6 left with this card on screen. Supported / Today / This month / More with no helper. Date windows use device TZ, not IST.",
          ],
          [
            "Low",
            "Taste",
            "Compact rows",
            "“Account guess:” and channel UNKNOWN",
            "Salary: “14/08/26 10:30am · ••••4321 · UNKNOWN”, Account guess: SBI ••••4321, Confidence 72%.",
          ],
          [
            "Low",
            "Taste",
            "Settings",
            "Stop Sync remains visible while off (disabled)",
            "Start + Stop always stacked. Discovery name “Ftracker” is shown; browsers cannot use mDNS.",
          ],
          [
            "Low",
            "Taste",
            "Display math",
            "MoneyFormats divides paise with Double for display only",
            "Storage stays Long paise. Display uses / 100.0. Fine for INR rupees; not a user-visible float in this session.",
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
            "Turn on capture to start tracking. Two Turn on capture buttons. Needs review / dues still rendered empty.",
            "Honest, but noisy. The privacy note is promised; on this moto, install enabled the listener before the dialog.",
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
            "Add a card, or wait for finance alerts that include card or account digits. Button + FAB.",
            "Correct. Duplicate add affordances. After capture, the list is a needs-approval queue, not a wallet.",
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
              Groceries + Approve moved BigBasket with snackbar Undo. Compact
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
            "No phone UI. Dashboard-only. Home budget comparison never appeared (no caps set).",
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
            "Unsupported compact queue, category long-press rename, custom date filter",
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
            TalkBack: “5 new notifications”.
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
            cramped. Edit dialog: amount 500 without ₹, Uncategorized, Expense,
            UPI, last digits empty, Save and approve. Reject Zomato → “Removed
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
            statement + Undo paid. Edit card settings: bps + Archived; no
            Delete on this path.
          </Text>
        </Stack>
      </CollapsibleSection>
      <CollapsibleSection title="Settings and Sync Mode">
        <Stack gap={8}>
          <Text>
            Due reminders already on. Spending card: Budgets and Merchant rules.
            Reliability card has Notification access and Battery optimization
            buttons. Start Sync
            → in-app notification rationale → system “Allow Ftracker Dev to
            send you notifications?” → Connection card with Temporary PIN
            (large), Fallback URL on LAN, Copy URL, Discovery name Ftracker.
            Device curl health ok; GET / dashboard HTML 200. Stop Sync returned
            to off. Daily listener restored after the fixture window.
          </Text>
        </Stack>
      </CollapsibleSection>

      <Callout tone="info" title="Bug vs taste">
        First-run capture CTAs and listener race are still bugs. Period spend,
        Inbox chrome, account copy, unapproved dues, anchored snackbars, Open
        dashboard / Copy PIN, export checkbox, and phone Budgets / Merchant
        rules shipped 14 Aug. Capture heartbeat and Settings battery /
        notification-access buttons shipped the same day. Statement import and
        prior-month ledger still need the dashboard.
      </Callout>
    </Stack>
  );
}
