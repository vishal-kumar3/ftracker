import {
  BarChart,
  Callout,
  Card,
  CardBody,
  CardHeader,
  Code,
  CollapsibleSection,
  DiffStats,
  DiffView,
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
  useCanvasState,
  useHostTheme,
} from "cursor/canvas";

type CoverageStatus = "implemented" | "partial" | "missing" | "deferred";
type Severity = "blocker" | "high" | "medium" | "low";
type GapTrack = "incomplete" | "roadmap" | "ux" | "drift";
type GapFilter = "all" | Severity | "roadmap" | "drift";

type CoverageRow = {
  id: string;
  phase: string;
  area: string;
  planned: string;
  status: CoverageStatus;
  evidence: string;
};

type Gap = {
  id: string;
  severity: Severity;
  track: GapTrack;
  title: string;
  dailyUse: string;
  evidence: string;
  plan: string;
};

const AUDIT_DATE = "2026-08-14";

const COVERAGE: CoverageRow[] = [
  {
    id: "p0",
    phase: "0 Research",
    area: "Docs",
    planned: "plan.md index, research/, design/, phase files, finance-ui reading rule",
    status: "implemented",
    evidence: "plan.md, research/, design/, plans/, .cursor/rules/finance-ui-ux.mdc",
  },
  {
    id: "p1",
    phase: "1 Foundation",
    area: "Schema / IA",
    planned: "Room types, bottom nav Home/Inbox/Accounts/Settings, web Work/Manage",
    status: "implemented",
    evidence: "FtrackerDatabase.kt v12; main_navigation.xml; web/src/lib/router.ts",
  },
  {
    id: "p2-listen",
    phase: "2 Capture",
    area: "Listener + trust",
    planned: "Permission explainer before Settings; listener health on Home",
    status: "implemented",
    evidence: "PermissionPrompts.kt; HomeFragment capture CTA; FtrackerNotificationListener.kt",
  },
  {
    id: "p2-parser",
    phase: "2 Capture",
    area: "Parser",
    planned: "Axio-style auto-capture; failed/duplicate/low-confidence visible",
    status: "partial",
    evidence:
      "29 patterns in IndianBankTransactionPatterns.kt; unmatched stay in Inbox; ₹/promo gate drops silently (RegexTransactionParser.kt)",
  },
  {
    id: "p2-inbox",
    phase: "2 Capture",
    area: "Inbox",
    planned: "Approve/edit/reject; merchant, amount, account, confidence",
    status: "implemented",
    evidence: "mobile/docs/inbox.md; NotificationsViewModel.kt; card + compact + filters + undo",
  },
  {
    id: "p3-cards",
    phase: "3 Cards",
    area: "Card stack",
    planned: "Needs-setup, due, utilization, detail, mark-paid (not bank pay)",
    status: "implemented",
    evidence: "AccountsFragment.kt; DueTimeline.kt; PUT /statements/{id}/payment; CardStackTile.svelte",
  },
  {
    id: "p3-remind",
    phase: "3 Cards",
    area: "Due reminders",
    planned: "Grouped timeline; local notifications when implemented",
    status: "partial",
    evidence:
      "StatementDueScheduler.kt (AlarmManager one-shots; inexact without SCHEDULE_EXACT_ALARM; ponytail Doze ceiling)",
  },
  {
    id: "p4-dash",
    phase: "4 Dashboard",
    area: "Overview / Review / Ledger",
    planned: "Spend hero, exceptions, charts+takeaway, categorize+undo, search",
    status: "implemented",
    evidence: "OverviewView.svelte; ReviewView.svelte; LedgerView.svelte; ChartPanel.svelte",
  },
  {
    id: "p4-manage",
    phase: "4 Dashboard",
    area: "Budgets / Rules",
    planned: "First-class budgets and merchant rules",
    status: "partial",
    evidence:
      "Web BudgetsView/RulesView + GET/PUT /budgets /rules; no phone Fragments (feature/budgets and feature/rules are data/domain only)",
  },
  {
    id: "p5",
    phase: "5 Polish",
    area: "A11y / OEM",
    planned: "Reduced motion, TalkBack, OEM battery notes, QA gate",
    status: "implemented",
    evidence: "web/src/app.css prefers-reduced-motion; settings_reliability_body; HapticFeedbacks.kt",
  },
  {
    id: "ui",
    phase: "UI renovation",
    area: "Mobile + web chrome",
    planned: "Tokens, haptics, FAB outside scroll, Work/Manage shell",
    status: "implemented",
    evidence: "phase_ui_renovation.plan.md done; fragment_accounts.xml FAB outside NestedScrollView",
  },
  {
    id: "m1",
    phase: "M1",
    area: "Capture corpus",
    planned: "BHIM/Slice/SBI credits, BigText extraction, refund netting (G7/G8)",
    status: "implemented",
    evidence: "phase_m1_capture_reliability.plan.md; MoneyInSignals.kt; PeriodSpend.kt",
  },
  {
    id: "m2",
    phase: "M2",
    area: "Reconciliation",
    planned: "Statement lines ↔ notifications; statement_only misses",
    status: "implemented",
    evidence: "StatementLineMatcher.kt; POST /imports/statements; ImportView.svelte result panel",
  },
  {
    id: "m3",
    phase: "M3",
    area: "Statement PDFs",
    planned: "Broader bank statement formats (named next after M2)",
    status: "missing",
    evidence: "registry.ts: HDFC credit card + SBI savings only; statement_examples/ has those two",
  },
  {
    id: "m4",
    phase: "M4",
    area: "Backup",
    planned: "Encrypted backup/restore (explicitly future; CSV is portability)",
    status: "deferred",
    evidence: "AGENTS.md; csv_export.md; allowBackup=false; no restore path",
  },
  {
    id: "csv",
    phase: "Portability",
    area: "CSV export",
    planned: "User-directed ledger dump while auto-backup stays off",
    status: "implemented",
    evidence: "CsvLedgerExporter.kt from Inbox overflow; no CSV import (csv_export.md)",
  },
  {
    id: "cats",
    phase: "Catalog",
    area: "Categories",
    planned: "User-editable catalog; one categoryId; Inbox chips + Add",
    status: "implemented",
    evidence: "ledger_categories Room v12; CategoryStore; GET/PUT /categories; Inbox chips",
  },
  {
    id: "sync",
    phase: "Sync Mode",
    area: "LAN API",
    planned: "Attended Ktor :8080, PIN in memory, LWW, SPA from APK",
    status: "implemented",
    evidence: "SyncApi.kt; KtorSyncServer.kt; copyDashboardAssets onlyIf web/dist/index.html exists",
  },
];

const GAPS: Gap[] = [
  {
    id: "b1",
    severity: "blocker",
    track: "incomplete",
    title: "Amount gate requires Rs/INR — ₹ alerts never even reach Inbox",
    dailyUse:
      "GPay, PhonePe, and many bank apps post “Paid ₹120 to …”. The pre-match gate looks only for Rs/INR, so those notifications are dropped before Room. The user never sees an unmatched row to fix.",
    evidence:
      "RegexTransactionParser.kt amountSignal = \\b(?:rs\\.?|inr)\\s*[0-9,]+ ; hasTransactionSignal returns isFinancialCandidate=false; listener then returns without capture. Zero ₹ fixtures in RegexTransactionParserTest.kt.",
    plan: "Phase 2 acceptance: pending items show merchant/amount; “do not hide parser failures.” Silent drop hides the failure. M1 kept failed/duplicate/low-confidence honest for finance-like alerts only.",
  },
  {
    id: "b2",
    severity: "blocker",
    track: "incomplete",
    title: "No way to record a spend the parser never saw",
    dailyUse:
      "Cash kirana, ATM, SMS-only banks, and silent ₹ misses cannot be typed in. Sync has no POST /transactions create. Statement import recovers misses only for HDFC CC and SBI savings PDFs, and only from the dashboard.",
    evidence:
      "SyncApi.kt transactions routes: GET, PUT category, PUT annotations, DELETE — no POST. EditTransactionDialog edits existing candidates only. csv_export.md: CSV import not implemented.",
    plan: "Product thesis is capture-first (plan.md). Axio research lists correction, not cash entry. Still blocks a real mixed cash+UPI Indian month. Not in any phase Out Of Scope list as a promised feature — listed because daily expense tracking breaks without a fallback.",
  },
  {
    id: "h1",
    severity: "high",
    track: "ux",
    title: "Phone has no ledger — search/recategorize after approve needs the dashboard",
    dailyUse:
      "Inbox categorizes at capture. After approve, Home shows 5 recent rows from the non-dismissed alert stream (pending mixed with reviewed). Card detail activity is 50 read-only rows. Month search, notes, and recategorize live on web Review/Ledger behind Sync Mode.",
    evidence:
      "main_navigation.xml: Home, Inbox, Accounts, Settings only. HomeViewModel RECENT_LIMIT=5 from observeInbox(). CardDetailViewModel ACTIVITY_LIMIT=50, adapter isClickable=false. Web LedgerView.svelte is the dense workspace.",
    plan: "plan.md: web is the rich dashboard for review/analytics/categorization. Phone 5-second loop is Home (design/mobile_home.design.md). Gap vs Axio-like phone-only tracking, not vs Phase 4’s intended split — still a daily hole if the user never starts Sync.",
  },
  {
    id: "h2",
    severity: "high",
    track: "incomplete",
    title: "Budgets and merchant rules cannot be edited on the phone",
    dailyUse:
      "Home can compare month spend to the sum of Room budgets, but there is no Budgets or Rules screen on Android. Rules only apply on Inbox approve. A laptop + Sync session is required to set caps or “Swiggy → dining”.",
    evidence:
      "feature/budgets/ and feature/rules/ have data+domain only (no presentation/). HomeViewModel sums budgetStore.observeBudgets(). Web BudgetsView.svelte / RulesView.svelte persist via GET/PUT /api/v1/budgets and /rules.",
    plan: "Phase 4: “Budgets and rules remain first-class” on the dashboard. Phone SoT is AGENTS.md. Incomplete for a phone-is-source-of-truth daily loop.",
  },
  {
    id: "h3",
    severity: "high",
    track: "roadmap",
    title: "Statement PDF import covers two products only (M3 unbuilt)",
    dailyUse:
      "Axis / ICICI / SBI / Kotak / HDFC savings (and most other) PDFs throw “No supported statement format”. Capture misses for those cards cannot be backfilled from the statement.",
    evidence:
      "web/src/lib/statements/registry.ts STATEMENT_TEXT_PARSERS = hdfc-credit-card, sbi-savings. Phone import accepts sourceBankCode SBI or HDFC (local_sync.md). statement_examples/ has those two folders.",
    plan: "phase_m2_reconciliation.plan.md: “Next milestone: M3 Statements (broader formats)”. Phase 3/5 Out Of Scope: broad PDF OCR.",
  },
  {
    id: "h4",
    severity: "high",
    track: "incomplete",
    title: "Bank regex corpus misses common Indian debit paths",
    dailyUse:
      "Named patterns exist for HDFC/SBI/Axis/ICICI/Slice/Yes/IDFC/BOB/PNB UPI or CC slices. Kotak has credit (receive) only. No dedicated PhonePe/GPay/Paytm, Amex, OneCard, Canara, Federal, IndusInd. generic-debit requires an available-balance clause, so many CC/UPI bodies never match and sit as Unsupported — unless they already failed the ₹ gate.",
    evidence:
      "IndianBankTransactionPatterns.kt ids (29). knownBankCodes in RegexTransactionParser.kt: HDFC AXIS SBI ICICI KOTAK SLICE IDFC YES BOB PNB. generic-debit regex requires (?:avl|available|bal).",
    plan: "M1 expanded a credit corpus, not full issuer coverage. Phase 2: “do not hide parser failures” — unmatched Inbox helps only when the gate passes.",
  },
  {
    id: "h5",
    severity: "high",
    track: "roadmap",
    title: "No encrypted backup or CSV restore — uninstall/wipe loses the ledger",
    dailyUse:
      "allowBackup=false by design. CSV export from Inbox overflow is plaintext and one-way. There is no restore. Phone loss or app uninstall is unrecoverable unless the user already exported.",
    evidence: "AndroidManifest allowBackup=false. csv_export.md: “Import / restore from CSV is not implemented.” AGENTS.md: encrypted backup still future.",
    plan: "phase_m2: “then M4 encrypted backup”. Phase 5 Out Of Scope: cloud backup. Intentional deferral that still blocks real-life durability.",
  },
  {
    id: "h6",
    severity: "high",
    track: "ux",
    title: "Statement import and dense review require Sync Mode plus a browser",
    dailyUse:
      "PDF bytes stay in the browser by design. A phone-only user must Start Sync Mode and open the SPA (same-origin if web/dist was packed into the APK). If copyDashboardAssets skipped because dist is missing, there is no Import/Review/Ledger UI at all.",
    evidence:
      "mobile/app/build.gradle.kts copyDashboardAssets onlyIf ../web/dist/index.html exists. ImportView.svelte posts to POST /api/v1/imports/statements. M2 Out Of Scope: “Mobile Inbox UI for misses.”",
    plan: "M2 implemented the matcher and Import page; mobile miss UI explicitly deferred.",
  },
  {
    id: "h7",
    severity: "high",
    track: "ux",
    title: "OEM battery savers can stop capture with little in-app recovery",
    dailyUse:
      "If the listener is killed, Home still shows “capture on” whenever notification access is granted — it does not prove the service is alive. New spends silently stop until the user notices pending count freeze.",
    evidence:
      "HomeViewModel.refreshListenerStatus uses NotificationManagerCompat.getEnabledListenerPackages. Settings copy: settings_reliability_body. mobile/docs/setup.md Capture reliability section.",
    plan: "Phase 5: “OEM battery notes, parser miss surfacing.” Notes shipped; liveness of the listener is still a hole.",
  },
  {
    id: "m-promo",
    severity: "medium",
    track: "incomplete",
    title: "Promo substring gate drops real alerts containing offer/sale/discount",
    dailyUse:
      "Any finance body that also contains “offer”, “sale”, or “discount” fails the gate and is not stored. Merchant names or “10% discount applied” on a real debit disappear.",
    evidence:
      "RegexTransactionParser.kt promotionalSignals. ignorePromotionalCreditCardOffer test covers pre-approved offer, not a debit that mentions discount.",
    plan: "Phase 2: honest failed parses. This path is not a visible failed parse.",
  },
  {
    id: "m-alarm",
    severity: "medium",
    track: "incomplete",
    title: "Due reminders are AlarmManager one-shots with a known Doze ceiling",
    dailyUse:
      "7 / 3 / 0 days before due can fire late or not at all without exact-alarm permission. Boot reschedule exists. Not WorkManager.",
    evidence:
      "StatementDueScheduler.kt ponytail comment; setAndAllowWhileIdle fallback; StatementDueBootReceiver.kt; Settings dueRemindersSwitch.",
    plan: "design/due_reminders.design.md: local notifications when implemented. Phase 3 shipped timeline + mark-paid; reminder reliability still partial.",
  },
  {
    id: "m-limit",
    severity: "medium",
    track: "ux",
    title: "Utilization is blank until the user types a credit limit",
    dailyUse:
      "Auto-detected cards have last digits but creditLimitMinor is null. Overview/Accounts cannot show usage % until setup. Outstanding/due still work from statements.",
    evidence: "AccountMetrics.kt requires creditLimitMinor > 0. AccountMatcher creates isApproved=false, creditLimitMinor=null. CardStackTile shows limit only when set.",
    plan: "design/card_stack.design.md: utilization on the row; needs-setup must be impossible to miss. Needs-setup chip exists; limit is still a manual field.",
  },
  {
    id: "m-dup",
    severity: "medium",
    track: "ux",
    title: "Possible duplicates are flagged, never mergeable",
    dailyUse:
      "Same spend from bank app + GPay can create two ledger rows. Chip “Possible duplicate” shows; there is no merge or “mark duplicate” action. Auto-approve of refunds is skipped when flagged.",
    evidence:
      "RoomTransactionInboxRepository findPossibleDuplicateId; never auto-merged (mobile/AGENTS.md). capture_review.design.md item action “mark duplicate” is not a UI control.",
    plan: "Intentional not to auto-merge (constraint). Manual mark-duplicate from the capture design is missing.",
  },
  {
    id: "m-home",
    severity: "medium",
    track: "ux",
    title: "Home “recent” is not the reviewed ledger",
    dailyUse:
      "It is the five newest parsed alerts that still have a live captured_alerts row and an approved account — including unreviewed pending. Statement-dismissed alerts never appear.",
    evidence: "HomeViewModel recentItems filter: hasParsedTransaction + approved accountId, take 5. InboxVisibleItems filters !isReviewed only in Inbox.",
    plan: "design/mobile_home.design.md: “Recent transactions list (merchant + signed amount).”",
  },
  {
    id: "m-link",
    severity: "medium",
    track: "roadmap",
    title: "Refunds do not link to the original debit; no reverse reconciliation",
    dailyUse:
      "Net spend subtracts tagged refund/cashback credits, but the original Swiggy debit stays. Notification-only gaps (no statement line) are not surfaced. M2 is one-way: statement → notification.",
    evidence:
      "mobile/docs/transaction_parser.md Future Work: pending/reversal linking; reverse reconciliation. M2 Out Of Scope: notification-only gaps.",
    plan: "Documented future work, not a missed Phase 2/3 checkbox.",
  },
  {
    id: "m-activity",
    severity: "medium",
    track: "ux",
    title: "Card activity on the phone is a read-only slice",
    dailyUse: "You can see the last 50 txns for a card but cannot tap to recategorize, add a note, or delete. That is dashboard-only.",
    evidence: "CardDetailActivityAdapter.kt isClickable=false. Web CardDetailView + TransactionRow annotations.",
    plan: "design/card_stack.design.md: activity list on card detail — list shipped, correction not on this surface.",
  },
  {
    id: "l-index",
    severity: "low",
    track: "drift",
    title: "plan.md does not index M1–M4 or the Import route",
    dailyUse: "Agents following plan.md → phases miss the milestones that actually sequenced capture and statements.",
    evidence: "plan.md Phases list: 0–5 + UI renovation. plans/ has phase_m1, phase_m2. web router includes #/import. plan.md dated Jul 17; M1/M2 dated Jul 21.",
    plan: "plan.md itself.",
  },
  {
    id: "l-sms",
    severity: "low",
    track: "drift",
    title: "Phase 2 plan still says “Notification/SMS inbox review”",
    dailyUse: "No READ_SMS. Copy in the phase file disagrees with the product constraint.",
    evidence: "plans/phase_2_mobile_capture.plan.md Scope. AGENTS.md: notification listener only.",
    plan: "Phase 2 Scope vs AGENTS.md Security.",
  },
  {
    id: "l-budgets-doc",
    severity: "low",
    track: "drift",
    title: "Dashboard design still says budgets/rules are browser-local only",
    dailyUse: "Implementers could reintroduce a second SoT. Code already migrated to phone Room when Sync is connected.",
    evidence:
      "design/web_dashboard.design.md line 26 vs web/AGENTS.md and BudgetsView.svelte “Phone is source of truth when Sync Mode is connected.”",
    plan: "design/web_dashboard.design.md vs AGENTS.md.",
  },
  {
    id: "l-research",
    severity: "low",
    track: "drift",
    title: "Research “current gaps” still list haptics, FAB-in-scroll, night tokens",
    dailyUse: "Stale research would send a renovation pass at already-shipped work.",
    evidence:
      "research/user_pain_points.research.md “Ftracker-specific current gaps.” Code: HapticFeedbacks.kt; fragment_accounts.xml FAB outside scroll; values-night tokens. phase_ui_renovation.plan.md marked done.",
    plan: "research/user_pain_points.research.md vs UI renovation status.",
  },
  {
    id: "l-inbox-design",
    severity: "low",
    track: "drift",
    title: "Capture-review design wants approved/failed/duplicate filters",
    dailyUse: "Inbox is unreviewed-only by later product rule. Compact filters are Supported/Unsupported × date × account. Approved lives in the ledger, not Inbox.",
    evidence: "design/capture_review.design.md Layout. InboxVisibleItems.from keeps !isReviewed. InboxListFilter.kt. AGENTS.md Inbox vs dashboard pending.",
    plan: "Later AGENTS.md convention wins; design file not updated.",
  },
  {
    id: "l-rewards",
    severity: "low",
    track: "ux",
    title: "Per-category reward bps JSON has no editor; CSV is buried in Inbox overflow",
    dailyUse:
      "Account edit can set rewardBaseBps; mobile save forces rewardCategoryJson=null. Estimated rewards MTD shows when bps is set. CSV export is Inbox menu, not Settings.",
    evidence: "AccountsViewModel rewardCategoryJson=null on create/update. AccountMetrics.estimateRewardsMinor. NotificationsViewModel.ExportCsv.",
    plan: "design/card_stack.design.md: rewards estimate if available — estimate exists; category overrides do not. csv_export.md flow starts at Inbox overflow.",
  },
];

const INTENTIONAL = [
  [
    "No cloud backend / remote auth / telemetry",
    "plan.md thesis; AGENTS.md. Sync is attended LAN only.",
  ],
  [
    "No READ_SMS / RECEIVE_SMS",
    "AGENTS.md unless the user explicitly accepts the tradeoff. Phase 2 SMS wording is drift, not a build task.",
  ],
  [
    "Money is Long paise (amountMinor), INR only",
    "AGENTS.md. PeriodSpend / aggregates stay in minor units.",
  ],
  [
    "Android auto-backup off",
    "allowBackup=false. CSV is the portability path; encrypted backup is M4, not a regression.",
  ],
  [
    "Sync PIN never persisted; CORS only Vite :5173",
    "In-memory 4-digit PIN, constant-time compare (SyncPin). Trusted LAN, no TLS — documented in local_sync.md Not in this phase.",
  ],
  [
    "No in-app bill payment or rewards marketplace",
    "Phase 3 Out Of Scope. Mark-paid updates card_statements.paidMinor/status only.",
  ],
  [
    "Possible duplicates never auto-merged",
    "mobile/AGENTS.md Do not. Flag possibleDuplicateOfId instead.",
  ],
  [
    "Dashboard “pending review” ≠ phone Inbox",
    "AGENTS.md: Inbox is isReviewed=false; dashboard pending is reviewed + categoryId null.",
  ],
  [
    "No Compose, Hilt, extra Gradle modules, or new design system",
    "mobile/AGENTS.md / web/AGENTS.md. XML + ViewBinding; Svelte 5 + app.css tokens.",
  ],
  [
    "Statement PDF bytes never leave the browser",
    "web/AGENTS.md. Only parsed rows POST to the phone.",
  ],
];

const JOURNEY: Array<{
  step: string;
  status: CoverageStatus;
  detail: string;
}> = [
  {
    step: "1. Bank / UPI notification",
    status: "partial",
    detail:
      "Listener captures every package except Ftracker itself (FtrackerNotificationListener.kt), preferring EXTRA_BIG_TEXT / lines / MessagingStyle. SMS inbox is not read. If the bank never posts a notification, the chain never starts.",
  },
  {
    step: "2. Finance gate + first regex win",
    status: "partial",
    detail:
      "NFKC + Rs/INR amount + strong verb, minus promo/failed. Statement due patterns run first and create card_statements, then dismiss the alert. ₹ and promo hits never become Inbox rows. Matched regex → candidate; unmatched finance-like → compact Unsupported.",
  },
  {
    step: "3. Inbox review",
    status: "implemented",
    detail:
      "Card queue: swipe/Approve, category chips, Add find-or-create, Show alert, Discard+undo. Compact: filters, bulk approve, CSV. Refund/cashback/repayment/bill_payment auto-approve unless possible duplicate. This slice matches mobile/docs/inbox.md and Phase 2 acceptance.",
  },
  {
    step: "4. Ledger + categories",
    status: "partial",
    detail:
      "Approve writes isReviewed and may apply a merchant rule. Catalog is Room ledger_categories (13 seeds). Later recategorize, notes/tags, search, and uncategorized Review are dashboard routes behind Sync. Phone Home is not a ledger.",
  },
  {
    step: "5. Cards, due, utilization",
    status: "implemented",
    detail:
      "Unapproved auto-accounts are a needs-setup chip. Due groups Overdue / Due soon / Later / Paid on Accounts and web Cards. Mark-paid is local. Utilization needs a typed credit limit. Estimated rewards MTD if rewardBaseBps is set.",
  },
  {
    step: "6. Statement import",
    status: "partial",
    detail:
      "Browser PDF unlock → registry first-match → POST /imports/statements → StatementLineMatcher (reference, else unique IST-day amount+account). Misses insert tagged statement_only. Only HDFC CC and SBI savings parsers. No phone import UI.",
  },
  {
    step: "7. Sync dashboard",
    status: "implemented",
    detail:
      "Settings Start Sync Mode → Ktor :8080 + PIN. Overview/Review/Ledger/Import/Cards/Budgets/Rules hash routes. LWW on updatedAtEpochMs, 409 stale. SPA served if web/dist was copied into the APK.",
  },
  {
    step: "8. CSV export",
    status: "partial",
    detail:
      "Inbox overflow → confirm → SAF. Reviewed non-deleted rows; optional unmatched alerts. Formula-injection hardened. No restore. Encrypted backup is M4.",
  },
];

function statusTone(
  status: CoverageStatus
): "success" | "warning" | "danger" | "info" | "neutral" {
  switch (status) {
    case "implemented":
      return "success";
    case "partial":
      return "warning";
    case "missing":
      return "danger";
    case "deferred":
      return "info";
  }
}

function statusLabel(status: CoverageStatus): string {
  switch (status) {
    case "implemented":
      return "Shipped";
    case "partial":
      return "Partial";
    case "missing":
      return "Missing";
    case "deferred":
      return "Deferred";
  }
}

function severityTone(severity: Severity): "danger" | "warning" | "info" | "neutral" {
  switch (severity) {
    case "blocker":
      return "danger";
    case "high":
      return "warning";
    case "medium":
      return "info";
    case "low":
      return "neutral";
  }
}

function trackLabel(track: GapTrack): string {
  switch (track) {
    case "incomplete":
      return "Incomplete";
    case "roadmap":
      return "Roadmap";
    case "ux":
      return "UX hole";
    case "drift":
      return "Spec drift";
  }
}

function matchesFilter(gap: Gap, filter: GapFilter): boolean {
  if (filter === "all") {
    return true;
  }
  if (filter === "roadmap") {
    return gap.track === "roadmap";
  }
  if (filter === "drift") {
    return gap.track === "drift";
  }
  return gap.severity === filter;
}

function CoverageChart() {
  const theme = useHostTheme();
  const implemented = COVERAGE.filter((row) => row.status === "implemented").length;
  const partial = COVERAGE.filter((row) => row.status === "partial").length;
  const missing = COVERAGE.filter((row) => row.status === "missing").length;
  const deferred = COVERAGE.filter((row) => row.status === "deferred").length;
  return (
    <Stack gap={8}>
      <H3>Workstream status</H3>
      <Text size="small" tone="secondary">
        Count of audited workstreams (not weighted by user impact). Unit: workstreams. Source:
        plans/phase_*.plan.md plus Room v12, SyncApi.kt, parser registry, and web router as of{" "}
        {AUDIT_DATE}.
      </Text>
      <BarChart
        categories={["Workstreams"]}
        series={[
          { name: "Shipped", data: [implemented], tone: "success" },
          { name: "Partial", data: [partial], tone: "warning" },
          { name: "Missing", data: [missing], tone: "danger" },
          { name: "Deferred", data: [deferred], tone: "info" },
        ]}
        stacked
        height={160}
        valueSuffix=""
      />
      <Text size="small" tone="tertiary" style={{ color: theme.text.tertiary }}>
        Phase 2 parser, Phase 3 reminders, Phase 4 phone budgets/rules, and CSV restore keep this
        from reading as “all shipped.”
      </Text>
    </Stack>
  );
}

function CoverageTable() {
  return (
    <Stack gap={8}>
      <H2>Phase and area coverage</H2>
      <Text size="small" tone="secondary">
        Planned vs code. Status is from reading Kotlin/Svelte, not from plan checkboxes. Source:
        plans/ + implementation cited in Evidence.
      </Text>
      <Table
        headers={["Phase", "Area", "Status", "Evidence"]}
        columnAlign={["left", "left", "left", "left"]}
        striped
        stickyHeader
        rowTone={COVERAGE.map((row) => statusTone(row.status))}
        rows={COVERAGE.map((row) => [
          row.phase,
          row.area,
          statusLabel(row.status),
          row.evidence,
        ])}
      />
    </Stack>
  );
}

function JourneySection() {
  return (
    <Stack gap={8}>
      <H2>User journey — where the chain breaks</H2>
      <Text size="small" tone="secondary">
        Plan thesis loop: notification → inbox → ledger → categories → cards/due → statement import
        → sync dashboard → CSV. Open a step for the break note.
      </Text>
      {JOURNEY.map((item) => (
        <div key={item.step}>
          <CollapsibleSection
            title={item.step}
            trailing={
              <Text size="small" tone="secondary">
                {statusLabel(item.status)}
              </Text>
            }
            defaultOpen={item.status !== "implemented"}
          >
            <Text size="small">{item.detail}</Text>
          </CollapsibleSection>
        </div>
      ))}
    </Stack>
  );
}

function GapTable() {
  const [filter, setFilter] = useCanvasState<GapFilter>("gap-filter", "all");
  const visible = GAPS.filter((gap) => matchesFilter(gap, filter));
  const filters: Array<{ id: GapFilter; label: string }> = [
    { id: "all", label: "All" },
    { id: "blocker", label: "Blocker" },
    { id: "high", label: "High" },
    { id: "medium", label: "Medium" },
    { id: "low", label: "Low" },
    { id: "roadmap", label: "Roadmap" },
    { id: "drift", label: "Drift" },
  ];
  return (
    <Stack gap={10}>
      <H2>Prioritized gaps</H2>
      <Text size="small" tone="secondary">
        Severity is for a real Indian user tracking INR expenses and credit cards on the phone as
        source of truth. Roadmap = named next milestone, not a broken checkbox. Incomplete = started
        or gated but unusable for that job. UX hole = plan’s intended split (dense work on web)
        still leaves a daily hole. Drift = docs disagree with code.
      </Text>
      <Row gap={6} wrap>
        {filters.map((item) => (
          <div key={item.id}>
            <Pill
              active={filter === item.id}
              onClick={() => setFilter(item.id)}
              size="sm"
            >
              {item.label}
            </Pill>
          </div>
        ))}
      </Row>
      <Table
        headers={["Sev", "Kind", "Gap", "Why it matters", "Cite"]}
        striped
        stickyHeader
        rowTone={visible.map((gap) => severityTone(gap.severity))}
        rows={visible.map((gap) => [
          gap.severity,
          trackLabel(gap.track),
          gap.title,
          gap.dailyUse,
          `${gap.evidence} · ${gap.plan}`,
        ])}
      />
      <Text size="small" tone="tertiary">
        Showing {String(visible.length)} of {String(GAPS.length)} gaps. Filter is canvas-local.
      </Text>
    </Stack>
  );
}

function SpecDrift() {
  return (
    <Stack gap={12}>
      <H2>Spec drift</H2>
      <Text>
        Code and later AGENTS.md conventions already moved; a few plan/design files still describe
        the Jul 16–17 snapshot.
      </Text>
      <Card>
        <CardHeader trailing={<DiffStats additions={1} deletions={1} />}>
          design/web_dashboard.design.md vs web/AGENTS.md
        </CardHeader>
        <CardBody style={{ padding: 0 }}>
          <DiffView
            path="design/web_dashboard.design.md"
            showLineNumbers
            lines={[
              {
                type: "unchanged",
                content: "7. **Budgets / Rules** —",
                lineNumber: 26,
              },
              {
                type: "removed",
                content: "browser-local only; shared empty states and form chrome.",
                lineNumber: 26,
              },
              {
                type: "added",
                content:
                  "localStorage is a cache; connected Sync Mode uses phone Room (BudgetsView / RulesView).",
                lineNumber: 26,
              },
            ]}
          />
        </CardBody>
      </Card>
      <CollapsibleSection title="Other drift (plan vs code vs later AGENTS.md)" count={5}>
        <Stack gap={8}>
          <Text>
            <Text as="span" weight="semibold">
              plan.md Phases
            </Text>{" "}
            lists 0–5 and UI renovation only. Disk also has{" "}
            <Code>plans/phase_m1_capture_reliability.plan.md</Code> and{" "}
            <Code>phase_m2_reconciliation.plan.md</Code>. M3/M4 are named in M2, not as files.
          </Text>
          <Text>
            Phase 2 Scope still says “Notification/SMS inbox review.” Product forbids{" "}
            <Code>READ_SMS</Code> unless explicitly requested.
          </Text>
          <Text>
            <Code>design/capture_review.design.md</Code> wants pending/failed/duplicates/approved
            filters and a mark-duplicate action. Inbox is unreviewed-only; duplicates are
            auto-flagged; approved rows leave Inbox.
          </Text>
          <Text>
            <Code>research/user_pain_points.research.md</Code> still claims zero haptics, FAB inside
            NestedScrollView, and night theme reusing light surfaces. UI renovation shipped those
            fixes.
          </Text>
          <Text>
            Phase 4 status (2026-07-16) does not mention <Code>#/import</Code>, which shipped with
            M2.
          </Text>
        </Stack>
      </CollapsibleSection>
    </Stack>
  );
}

function Intentional() {
  return (
    <Stack gap={8}>
      <H2>Intentional non-gaps</H2>
      <Text size="small" tone="secondary">
        Product constraints. Do not file these as missing features unless the user changes the
        constraint.
      </Text>
      <Table
        headers={["Constraint", "Where it is written"]}
        striped
        rows={INTENTIONAL}
      />
    </Stack>
  );
}

export default function PlanImplementationGaps() {
  const theme = useHostTheme();
  const shipped = COVERAGE.filter((row) => row.status === "implemented").length;
  const remaining = COVERAGE.length - shipped;
  const blockers = GAPS.filter((gap) => gap.severity === "blocker").length;
  const highs = GAPS.filter((gap) => gap.severity === "high").length;
  const mediums = GAPS.filter((gap) => gap.severity === "medium").length;
  const lows = GAPS.filter((gap) => gap.severity === "low").length;

  return (
    <Stack gap={24}>
      <Stack gap={8}>
        <H1>Ftracker plan vs implementation</H1>
        <Text tone="secondary">
          Honest gap analysis for a local-first India/INR expense and credit-card tracker. Plans on
          disk vs Room v12, Sync API, notification parser, Inbox, Home, Accounts, statement import,
          and dashboard routes. Audited {AUDIT_DATE}. No app code was changed.
        </Text>
      </Stack>

      <Grid columns={4} gap={12}>
        <Stat value={String(shipped)} label="Workstreams shipped" tone="success" />
        <Stat value={String(remaining)} label="Partial / missing / deferred" tone="warning" />
        <Stat value={String(blockers)} label="Blocker gaps" tone="danger" />
        <Stat
          value={`${highs} / ${mediums} / ${lows}`}
          label="High / medium / low"
          tone="info"
        />
      </Grid>

      <Callout tone="danger" title="Biggest break in the daily loop">
        Capture is the product. The parser gate requires an ASCII Rs/INR amount, so rupee-symbol
        notifications never become Inbox rows. There is also no manual transaction create — cash and
        silent misses have no fallback except a two-bank statement import that itself needs Sync
        Mode. Phases 0–5, UI renovation, M1, and M2 are otherwise largely shipped.
      </Callout>

      <CoverageChart />
      <Divider />
      <CoverageTable />
      <Divider />
      <JourneySection />
      <Divider />
      <GapTable />
      <Divider />
      <SpecDrift />
      <Divider />
      <Intentional />

      <Stack gap={6}>
        <H2>Sources read</H2>
        <Text size="small" tone="secondary">
          Plans: plan.md; plans/phase_0_research.plan.md; phase_1_foundation.plan.md;
          phase_2_mobile_capture.plan.md; phase_3_cards_and_due_dates.plan.md;
          phase_4_web_dashboard.plan.md; phase_5_polish_and_reliability.plan.md;
          phase_m1_capture_reliability.plan.md; phase_m2_reconciliation.plan.md;
          phase_ui_renovation.plan.md. Design: index, common_components, mobile_home,
          capture_review, card_stack, due_reminders, web_dashboard. Research: index, axio, cred,
          user_pain_points, feature_opportunity_map, feasibility. Code: AGENTS.md, mobile/AGENTS.md,
          web/AGENTS.md, FtrackerDatabase.kt, SyncApi.kt, IndianBankTransactionPatterns.kt,
          RegexTransactionParser.kt, Inbox/Home/Accounts/Settings, statements/registry.ts,
          router.ts.
        </Text>
        <Text size="small" tone="tertiary" style={{ color: theme.text.tertiary }}>
          Plan files not found: plans/phase_m3_*.plan.md, plans/phase_m4_*.plan.md (M3/M4 are named
          only as next milestones inside phase_m2_reconciliation.plan.md).
        </Text>
      </Stack>
    </Stack>
  );
}
