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
      <Stat value="6" label="High" tone="warning" />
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

      <Callout tone="warning" title="Phone-only daily use still has sharp edges">
        Home This month lists reviewed spends with search and tap-to-recategorize.
        Inbox card now has Edit; compact parsed rows are Approve / Edit / Discard.
        Unapproved-card setup, enum strings, and Sync/export chrome still get in the
        way. Prior months stay on the dashboard.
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
            "Home empty + with data; Inbox card/compact/filters/overflow/export/clear/edit; Accounts + due timeline + add/edit; Card detail + mark paid; Settings; Sync start/stop",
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
        0 blocker · 6 high · 11 medium · 7 low. Taste called out separately
        from bugs. Counts are unique issues, not screenshot repeats. Period
        spend math, Add a spend, Home this-month ledger, Inbox title, matching
        card/compact swipe, card Edit, compact Discard-only, unmatched hint,
        and UPI vs Card labels shipped 14 Aug 2026.
      </Text>

      <H2>Journey scorecard</H2>
      <Text tone="secondary">
        Scores are 1–10 for a daily INR user on the phone alone. Higher is
        smoother. Friction bar below is (10 − score) per job.
      </Text>
      <UsageBar
        total={50}
        topLeftLabel="Friction remaining across five jobs"
        topRightLabel="22 / 50  (sum of 10 − score)"
        segments={[
          { id: "capture", value: 4, color: "yellow" },
          { id: "review", value: 3, color: "yellow" },
          { id: "spend", value: 3, color: "yellow" },
          { id: "cards", value: 5, color: "orange" },
          { id: "export", value: 7, color: "red" },
        ]}
      />
      <Table
        headers={["Job", "Score", "What I did", "What I got"]}
        columnAlign={["left", "right", "left", "left"]}
        rowTone={["warning", "info", "info", "warning", "danger"]}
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
            "Hero ₹75. This month lists the reviewed kirana debit. Search miss shows an empty state. Recategorize stuck Groceries on the row. Prior months still need the dashboard.",
          ],
          [
            "When is the card due / how much available?",
            "5/10",
            "Accounts + HDFC ••••1234 detail + Mark paid",
            "Due hint is excellent. Meta shows CREDIT_CARD and “open”. Available/utilization missing until you type a limit. Kotak due hidden until that card is approved. FAB covers the approved row.",
          ],
          [
            "Export / dashboard on laptop",
            "3/10",
            "Inbox ⋮ Export CSV; Settings Start Sync Mode; curl health on device",
            "Export is three stacked buttons with Cancel in the middle. Sync copy says HTTP server / Room / 127.0.0.1. No Open dashboard, no Copy PIN. Dashboard HTML is packaged but you must leave the app.",
          ],
        ]}
      />
      <Text size="small" tone="tertiary">
        Source: {SOURCE}
      </Text>

      <H2>Worst three</H2>
      <Grid columns={1} gap={12}>
        <WorstIssue
          title="New cards arrive as a wall of Needs approval"
          screen="Accounts after one evening of alerts"
          expected="HDFC, SBI, Axis, Kotak show due, available, and a tap-through. Maybe one confirm."
          got="AXIS BANK “BANK · —”, HDFC CREDIT_CARD ••••4608, KOTAK CREDIT_CARD, SBI BANK “BANK · —”, SBI ••••4321 — all Needs approval. Row tap does nothing. Approve opens Display name + Credit limit + “Reward rate in bps (100 = 1%)”. Unapproved Kotak due is omitted from Due timeline."
          why="Approving a payment auto-approves that one account. Every other last-4 from the same day is still a blocker, dressed in enum strings."
        />
        <WorstIssue
          title="August spend used to count the Inbox queue"
          screen="Home hero — shipped 14 Aug 2026"
          expected="₹450 approved groceries, refunds already netted, pending items clearly separate."
          got="Was ₹3,512 with pending + duplicate. PeriodSpend now skips !isReviewed and possibleDuplicateOfId. Pending-only Home hides the spend figure (ADB recheck)."
          why="The first thing you look at after a UPI ping is this hero. Counting queue items made the product feel wrong on day one — that arithmetic is fixed; still no category breakdown on the phone."
        />
        <WorstIssue
          title="Laptop dashboard is a treasure hunt"
          screen="Settings / Sync Mode"
          expected="Open dashboard, copy PIN, copy URL. Copy that a person can follow."
          got="No Open dashboard. No Copy PIN (only Copy URL). Copy: “local HTTP server”, “Room data”, “OEMs”, “127.0.0.1:8080”."
          why="The SPA is already packaged in the APK. Finding it still requires leaving the app and knowing what a bind address is."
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
          "warning",
          "warning",
          "warning",
          "warning",
          "warning",
          "warning",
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
            "High",
            "Bug",
            "Accounts / card detail",
            "Raw enums in the UI: CREDIT_CARD, BANK · —, status “open” / “paid”",
            "HDFC ••••4608 “CREDIT_CARD · ••••4608”. Due meta “Due 28 Mar 2026 · open”. Axis UPI created “AXIS BANK / BANK · —”.",
          ],
          [
            "High",
            "Gap",
            "Accounts",
            "Unapproved cards hide dues and ignore taps; approve asks for bps",
            "Kotak bill captured but not in Due timeline until approved. Approve dialog: “Reward rate in bps (100 = 1%)”.",
          ],
          [
            "High",
            "Bug",
            "Global",
            "Snackbars sit on the bottom nav",
            "“Moved to ledger”, “Removed from inbox”, “Statement marked paid” all at y≈2200 overlapping Home/Inbox/Accounts/Settings.",
          ],
          [
            "High",
            "Gap",
            "Settings / Sync",
            "Laptop dashboard is a treasure hunt; copy is developer-speak",
            "No Open dashboard. No Copy PIN (only Copy URL). Copy: “local HTTP server”, “Room data”, “OEMs”, “127.0.0.1:8080”. PIN also in the Sync notification string.",
          ],
          [
            "High",
            "Bug",
            "Inbox overflow",
            "Export CSV dialog: Cancel between two export actions",
            "Buttons: Reviewed only / Cancel / Include raw alerts. Body always the reviewed-only warning. Checkbox from the docs is gone.",
          ],
          [
            "High",
            "Gap",
            "Phone vs dashboard",
            "Budgets, merchant rules, statement import, full ledger live only on the dashboard",
            "Home can show “of ₹X budgeted” but Settings has no budget UI. BigBasket did not auto-pick Groceries. PDF import is #/import on the SPA.",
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
            "Medium",
            "Gap",
            "Capture reliability",
            "Wall of advice, no button to battery settings or notification access",
            "Tells you to exempt Ftracker from OEM battery optimization and “tap Refresh on the dashboard” — neither is a control.",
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
            Due reminders already on. Reliability paragraph, no CTA. Start Sync
            → in-app notification rationale → system “Allow Ftracker Dev to
            send you notifications?” → Connection card with Temporary PIN
            (large), Fallback URL on LAN, Copy URL, Discovery name Ftracker.
            Device curl health ok; GET / dashboard HTML 200. Stop Sync returned
            to off. Daily listener restored after the fixture window.
          </Text>
        </Stack>
      </CollapsibleSection>

      <Callout tone="info" title="Bug vs taste">
        Enum strings, snackbar overlap, export button order, and listener race
        are bugs. Period spend math, Add a spend, Home this-month ledger, Inbox
        title, matching card/compact swipe, card Edit, compact Discard-only,
        unmatched hint, and UPI vs Card labels shipped 14 Aug.
        “Confidence 95%”, bps, Room/HTTP copy, and chip taxonomy are taste that
        still blocks a non-developer. Missing phone budgets / rules / import is
        a product gap, not a visual nit.
      </Callout>
    </Stack>
  );
}
