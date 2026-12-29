import type { SyncAccount, SyncStatement, SyncTransaction } from "../api/types";
import { NOT_RECURRING, istDayStartMs, spendKindOf } from "./aggregates";
import { MAX_TAGS } from "../transactions/tags";
import { classifyDueGroup } from "./dueTimeline";
import type { SpendBridge } from "./spendBridge";
import {
  addDays,
  daysBetween,
  istDateIso,
  merchantKey,
  previousEquivalent,
  type SpendComparisonResult,
  type SpendPeriod,
} from "./spendComparison";

export type InsightKind = "change" | "one_off" | "budget_pace" | "card_due" | "new_habit" | "recurring";

/**
 * One line of the insight strip (mirrors the phone's `Insight`). Amounts are positive paise except `change`,
 * which is signed. `rowIds` are the transactions behind it; `dateMs` is the next expected day for `recurring`
 * and the largest row's day for `one_off`.
 * `budget_pace`: `subjectId` = category, `amountMinor` spent so far, `causeMinor` today's pace, `capMinor` the
 * (prorated) cap, `count` = categories ahead. `card_due`: `subjectId` = account, `amountMinor` outstanding,
 * `dateMs` due date, `isOverdue`, `count` = card bills needing attention; no rows (it opens the card).
 */
export type Insight = {
  kind: InsightKind;
  merchantKey: string | null;
  amountMinor: number;
  causeMinor: number;
  count: number;
  cadenceDays: number;
  dateMs: number;
  rowIds: string[];
  subjectId?: string | null;
  capMinor?: number;
  isOverdue?: boolean;
};

/** Budgets and card bills for the strip. `scopeAccountId` is null for Combined. */
export type InsightContext = {
  budgets?: readonly { categoryId: string; amountMinor: number }[];
  statements?: readonly SyncStatement[];
  accounts?: readonly SyncAccount[];
  scopeAccountId?: string | null;
  /** Two or more ids hide budget pace and keep card due inside the set. */
  scopeAccountIds?: readonly string[] | null;
  /** The comparison basis periods (one, or several for an average). Default: the previous equivalent. */
  comparisonPeriods?: readonly SpendPeriod[];
};

export const MAX_INSIGHTS = 5;
const MAX_NEW_HABITS = 2;
const NEW_HABIT_MIN_ROWS = 3;
const RECURRING_MIN_OCCURRENCES = 3;
const RECURRING_LOOKAHEAD_DAYS = 7;
/** A charge this many days late still shows (with its expected day) instead of vanishing. */
const RECURRING_LATE_DAYS = 3;
/** Ahead of pace only counts once the gap is at least this share of the cap (or the cap is passed). */
const BUDGET_AHEAD_MIN_PERCENT = 10;
/** Same flat month as the phone's PeriodSpend proration. */
const PRORATE_DAYS = 30;
const UNKNOWN = "unknown";

/** Cadence in days, with the inclusive gap range a regular gap falls in. */
const CADENCES: readonly [number, number, number][] = [
  [7, 5, 9],
  [30, 25, 35],
  [91, 80, 102],
  [365, 345, 385],
];

function dayStartMs(iso: string): number {
  const [y, m, d] = iso.split("-").map(Number);
  return istDayStartMs(y, m - 1, d);
}

function byTimeThenId(a: SyncTransaction, b: SyncTransaction): number {
  return a.occurredAtEpochMs - b.occurredAtEpochMs || (a.id < b.id ? -1 : a.id > b.id ? 1 : 0);
}

function groupByMerchant(rows: readonly SyncTransaction[]): Map<string, SyncTransaction[]> {
  const out = new Map<string, SyncTransaction[]>();
  for (const row of rows) {
    const key: string = merchantKey(row.merchantName);
    out.set(key, [...(out.get(key) ?? []), row]);
  }
  return out;
}

/**
 * Picks 0-5 insights in priority order: change with cause, one-offs, budget pace, card due, new habits (up to 2),
 * upcoming recurring. `rows` must already be scoped (`scopeRows`). A kind with nothing to say is skipped, so the list can be empty.
 */
export function pickInsights(
  rows: readonly SyncTransaction[],
  period: SpendPeriod,
  result: SpendComparisonResult,
  bridge: SpendBridge,
  nowMs: number,
  hideInvestments: boolean = false,
  context: InsightContext = {}
): Insight[] {
  const today: string = istDateIso(nowMs);
  const startMs: number = dayStartMs(period.startDate);
  const windowEndMs: number = Math.min(dayStartMs(period.endDateExclusive), dayStartMs(addDays(today, 1)));
  const spends: SyncTransaction[] = rows
    .filter((r) => spendKindOf(r, hideInvestments) === "gross")
    .sort(byTimeThenId);
  const inWindow: SyncTransaction[] = spends.filter((r) => r.occurredAtEpochMs >= startMs && r.occurredAtEpochMs < windowEndMs);
  const out: Insight[] = [];
  const change: Insight | null = pickChange(result, inWindow);
  if (change) out.push(change);
  const oneOff: Insight | null = pickOneOff(bridge);
  if (oneOff) out.push(oneOff);
  const isOpen: boolean = today >= period.startDate && today < period.endDateExclusive;
  const scopeAccountId: string | null = context.scopeAccountId ?? null;
  const scopeAccountIds: readonly string[] | null =
    context.scopeAccountIds && context.scopeAccountIds.length >= 2 ? context.scopeAccountIds : null;
  const isCombined: boolean = scopeAccountId === null && scopeAccountIds === null;
  if (isOpen && isCombined && period.kind !== "rolling") {
    const pace: Insight | null = pickBudgetPace(inWindow, context.budgets ?? [], period, today);
    if (pace) out.push(pace);
  }
  if (isOpen) {
    const due: Insight | null = pickCardDue(
      context.statements ?? [],
      context.accounts ?? [],
      scopeAccountId,
      scopeAccountIds,
      nowMs
    );
    if (due) out.push(due);
  }
  out.push(...pickNewHabits(inWindow, spends, context.comparisonPeriods ?? [previousEquivalent(period)]));
  if (today < period.endDateExclusive) {
    const recurring: Insight | null = pickRecurring(spends, today, nowMs);
    if (recurring) out.push(recurring);
  }
  return out.slice(0, MAX_INSIGHTS);
}

function pickChange(result: SpendComparisonResult, inWindow: readonly SyncTransaction[]): Insight | null {
  if (result.deltaMinor === 0) {
    return null;
  }
  const cause = result.topMerchantCauses.find((c) => c.key !== UNKNOWN && c.deltaMinor > 0 === result.deltaMinor > 0);
  return {
    kind: "change",
    merchantKey: cause?.key ?? null,
    amountMinor: result.deltaMinor,
    causeMinor: cause?.deltaMinor ?? 0,
    count: 0,
    cadenceDays: 0,
    dateMs: 0,
    rowIds: cause ? inWindow.filter((r) => merchantKey(r.merchantName) === cause.key).map((r) => r.id) : [],
  };
}

function pickOneOff(bridge: SpendBridge): Insight | null {
  const flagged: SyncTransaction[] = [...bridge.rows.one_off].sort(byTimeThenId);
  if (flagged.length === 0) {
    return null;
  }
  // First row wins a tie, like Kotlin's maxByOrNull over the same order.
  const biggest: SyncTransaction = flagged.reduce((a, b) => (b.amountMinor > a.amountMinor ? b : a));
  return {
    kind: "one_off",
    merchantKey: merchantKey(biggest.merchantName),
    amountMinor: bridge.oneOffMinor,
    causeMinor: 0,
    count: flagged.length,
    cadenceDays: 0,
    dateMs: biggest.occurredAtEpochMs,
    rowIds: flagged.map((r) => r.id),
  };
}

/**
 * Budgeted categories over their cap, or ahead of today's pace by at least BUDGET_AHEAD_MIN_PERCENT of it.
 * Spend is gross to date (like the category causes). The monthly cap is prorated for anything but a calendar
 * month. Shows an over-cap category first, then the one furthest ahead.
 */
function pickBudgetPace(
  inWindow: readonly SyncTransaction[],
  budgets: readonly { categoryId: string; amountMinor: number }[],
  period: SpendPeriod,
  today: string
): Insight | null {
  const elapsed: number = daysBetween(period.startDate, today) + 1;
  const total: number = daysBetween(period.startDate, period.endDateExclusive);
  const ahead: Insight[] = [];
  for (const budget of budgets) {
    if (budget.amountMinor <= 0) continue;
    const cap: number = period.kind === "month" ? budget.amountMinor : Math.floor((budget.amountMinor * total) / PRORATE_DAYS);
    const rows: SyncTransaction[] = inWindow.filter((r) => r.categoryId === budget.categoryId);
    const spent: number = rows.reduce((t, r) => t + r.amountMinor, 0);
    const pace: number = Math.floor((cap * elapsed) / total);
    if (cap <= 0 || !(spent > cap || (spent - pace) * 100 >= cap * BUDGET_AHEAD_MIN_PERCENT)) continue;
    ahead.push({
      kind: "budget_pace",
      merchantKey: null,
      amountMinor: spent,
      causeMinor: pace,
      count: 0,
      cadenceDays: 0,
      dateMs: 0,
      rowIds: rows.map((r) => r.id),
      subjectId: budget.categoryId,
      capMinor: cap,
      isOverdue: false,
    });
  }
  const over = (i: Insight): number => (i.amountMinor > (i.capMinor ?? 0) ? 1 : 0);
  ahead.sort(
    (a, b) =>
      over(b) - over(a) ||
      b.amountMinor - b.causeMinor - (a.amountMinor - a.causeMinor) ||
      (a.subjectId! < b.subjectId! ? -1 : 1)
  );
  return ahead.length === 0 ? null : { ...ahead[0], count: ahead.length };
}

/**
 * The first overdue, else due-soon, card bill with money still owed, in scope. Only live, approved, unarchived
 * credit cards (the same set as cardCycleRows), so an archived or unknown card never leads the strip.
 */
function pickCardDue(
  statements: readonly SyncStatement[],
  accounts: readonly SyncAccount[],
  scopeAccountId: string | null,
  scopeAccountIds: readonly string[] | null,
  nowMs: number
): Insight | null {
  const known = new Set(
    accounts
      .filter((a) => a.kind === "CREDIT_CARD" && a.deletedAtEpochMs === null && !a.isArchived && a.isApproved)
      .map((a) => a.id)
  );
  const rank = { overdue: 0, due_soon: 1 } as const;
  const open = statements
    .filter((s) => s.deletedAtEpochMs === null && known.has(s.accountId) && s.totalDueMinor - s.paidMinor > 0)
    .filter((s) =>
      scopeAccountIds !== null
        ? scopeAccountIds.includes(s.accountId)
        : scopeAccountId === null || s.accountId === scopeAccountId
    )
    .map((s) => ({ s, group: classifyDueGroup(s.status, s.dueDateEpochMs, nowMs) }))
    .filter((x): x is { s: SyncStatement; group: "overdue" | "due_soon" } => x.group === "overdue" || x.group === "due_soon");
  open.sort(
    (a, b) =>
      rank[a.group] - rank[b.group] ||
      a.s.dueDateEpochMs - b.s.dueDateEpochMs ||
      (a.s.id < b.s.id ? -1 : a.s.id > b.s.id ? 1 : 0)
  );
  const first = open[0];
  if (!first) return null;
  return {
    kind: "card_due",
    merchantKey: null,
    amountMinor: first.s.totalDueMinor - first.s.paidMinor,
    causeMinor: 0,
    count: open.length,
    cadenceDays: 0,
    dateMs: first.s.dueDateEpochMs,
    rowIds: [],
    subjectId: first.s.accountId,
    capMinor: first.s.totalDueMinor,
    isOverdue: first.group === "overdue",
  };
}

/**
 * A merchant with gross spend on NEW_HABIT_MIN_ROWS+ distinct IST days in the window and none at all in the full
 * comparison period(s) (not just the same days to date).
 */
function pickNewHabits(
  inWindow: readonly SyncTransaction[],
  spends: readonly SyncTransaction[],
  comparisonPeriods: readonly SpendPeriod[]
): Insight[] {
  const ranges = comparisonPeriods.map((p) => [dayStartMs(p.startDate), dayStartMs(p.endDateExclusive)] as const);
  const seenBefore = new Set(
    spends
      .filter((r) => ranges.some(([a, b]) => r.occurredAtEpochMs >= a && r.occurredAtEpochMs < b))
      .map((r) => merchantKey(r.merchantName))
  );
  return [...groupByMerchant(inWindow)]
    .filter(
      ([key, group]) =>
        key !== UNKNOWN &&
        !seenBefore.has(key) &&
        new Set(group.map((r) => istDateIso(r.occurredAtEpochMs))).size >= NEW_HABIT_MIN_ROWS
    )
    .map(([key, group]): Insight => ({
      kind: "new_habit",
      merchantKey: key,
      amountMinor: group.reduce((t, r) => t + r.amountMinor, 0),
      causeMinor: 0,
      count: group.length,
      cadenceDays: 0,
      dateMs: 0,
      rowIds: group.map((r) => r.id),
    }))
    .sort((a, b) => b.amountMinor - a.amountMinor || (a.merchantKey! < b.merchantKey! ? -1 : 1))
    .slice(0, MAX_NEW_HABITS);
}

/**
 * A merchant whose latest IST days form a run of 3+ at one cadence, allowing one irregularity in the run (a missed
 * period, or one extra purchase between two regular ones, including after the last one). The next day is the run's
 * last day plus 7 days or 1/3/12 calendar months; it shows from RECURRING_LATE_DAYS late to RECURRING_LOOKAHEAD_DAYS
 * ahead. A merchant with any in-scope spend tagged `not_recurring` is skipped (the user dismissed it).
 */
function pickRecurring(spends: readonly SyncTransaction[], today: string, nowMs: number): Insight | null {
  const found: Insight[] = [];
  for (const [key, group] of groupByMerchant(spends.filter((r) => r.occurredAtEpochMs <= nowMs))) {
    if (key === UNKNOWN || group.some((r) => (r.tags ?? []).includes(NOT_RECURRING))) continue;
    const perDay = new Map<string, SyncTransaction>();
    for (const row of group) perDay.set(istDateIso(row.occurredAtEpochMs), row);
    const days: string[] = [...perDay.keys()].sort();
    let match: { cadence: number; run: number[] } | null = null;
    for (const c of CADENCES) {
      const run = recurringRun(days, c);
      if (run) {
        match = { cadence: c[0], run };
        break;
      }
    }
    if (!match) continue;
    const last: string = days[match.run[match.run.length - 1]];
    const next: string = nextRecurringDay(last, match.cadence);
    const away: number = daysBetween(today, next);
    if (away < -RECURRING_LATE_DAYS || away > RECURRING_LOOKAHEAD_DAYS) continue;
    found.push({
      kind: "recurring",
      merchantKey: key,
      amountMinor: perDay.get(last)!.amountMinor,
      causeMinor: 0,
      count: match.run.length,
      cadenceDays: match.cadence,
      dateMs: dayStartMs(next),
      rowIds: match.run.map((i) => perDay.get(days[i])!.id),
    });
  }
  found.sort((a, b) => a.dateMs - b.dateMs || (a.merchantKey! < b.merchantKey! ? -1 : 1));
  return found[0] ?? null;
}

/** Indexes (ascending) of the trailing run at `cadence`, or null when it has fewer than 3 days. Phone: `recurringRun`. */
export function recurringRun(days: readonly string[], cadence: readonly [number, number, number]): number[] | null {
  if (days.length < RECURRING_MIN_OCCURRENCES) return null;
  // Start at the last day, or treat the last day as the one extra purchase and start one earlier.
  for (const [start, skippedLast] of [
    [days.length - 1, false],
    [days.length - 2, true],
  ] as const) {
    const run = walkRun(days, cadence, start, skippedLast);
    if (run && run.length >= RECURRING_MIN_OCCURRENCES) return run;
  }
  return null;
}

function walkRun(days: readonly string[], cadence: readonly [number, number, number], start: number, irregular: boolean): number[] | null {
  if (start < 0) return null;
  const [, lo, hi] = cadence;
  if (irregular && daysBetween(days[start], days[start + 1]) >= lo) return null;
  let usedIrregular: boolean = irregular;
  let anchor: number = start;
  const run: number[] = [start];
  for (let i = start - 1; i >= 0; i--) {
    const gap: number = daysBetween(days[i], days[anchor]);
    if (gap >= lo && gap <= hi) {
      run.push(i);
      anchor = i;
    } else if (!usedIrregular && gap >= 2 * lo && gap <= 2 * hi) {
      run.push(i);
      anchor = i;
      usedIrregular = true;
    } else if (!usedIrregular && gap < lo) {
      usedIrregular = true;
    } else {
      break;
    }
  }
  return run.reverse();
}

/** Calendar months clamp to the month's last day, like java.time's plusMonths. */
function addMonthsIso(iso: string, months: number): string {
  const [y, m, d] = iso.split("-").map(Number);
  const total: number = y * 12 + (m - 1) + months;
  const ny: number = Math.floor(total / 12);
  const nm: number = (total % 12) + 1;
  const lastDay: number = new Date(Date.UTC(ny, nm, 0)).getUTCDate();
  return `${ny}-${String(nm).padStart(2, "0")}-${String(Math.min(d, lastDay)).padStart(2, "0")}`;
}

function nextRecurringDay(last: string, cadence: number): string {
  if (cadence === 7) return addDays(last, 7);
  if (cadence === 30) return addMonthsIso(last, 1);
  if (cadence === 91) return addMonthsIso(last, 3);
  return addMonthsIso(last, 12);
}

/**
 * The newest of `rows` that can take one more tag, so "Not recurring" never pushes out a tag the user set.
 * Null when every row is already full. One tagged row is enough to dismiss the merchant. Phone: `MoneyKindTags`.
 */
export function notRecurringTarget(rows: readonly SyncTransaction[]): SyncTransaction | null {
  const sorted = [...rows].sort((a, b) => b.occurredAtEpochMs - a.occurredAtEpochMs || (a.id < b.id ? 1 : -1));
  return sorted.find((r) => (r.tags ?? []).length < MAX_TAGS) ?? null;
}
