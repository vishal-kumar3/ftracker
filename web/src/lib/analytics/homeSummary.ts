import type { SyncAccount, SyncStatement, SyncTransaction } from "../api/types";
import { computeBridge } from "./spendBridge";
import {
  currentMonthBounds,
  monthlyBurn,
  spendContributionMinor,
  spendKindOf,
  sumSpendByCategory,
  type CategorySpend,
} from "./aggregates";
import { buildDueTimeline, type DueTimelineItem } from "./dueTimeline";
import { pickInsights, type Insight, type InsightContext } from "./insightStrip";
import {
  compareSpend,
  currentMonth,
  daysBetween,
  istDateIso,
  previousEquivalent,
  type ComparisonBasis,
} from "./spendComparison";

const IST_OFFSET_MS: number = 5.5 * 60 * 60 * 1000;
const WEEKDAYS: readonly string[] = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"];
const MONTHS: readonly string[] = [
  "January", "February", "March", "April", "May", "June",
  "July", "August", "September", "October", "November", "December",
];

/** Home's first line, e.g. "Wednesday evening". India has no DST, so IST is a fixed offset. */
export function greetingFor(nowMs: number): string {
  const ist: Date = new Date(nowMs + IST_OFFSET_MS);
  const hour: number = ist.getUTCHours();
  const part: string =
    hour < 5 ? "night" : hour < 12 ? "morning" : hour < 17 ? "afternoon" : hour < 21 ? "evening" : "night";
  return `${WEEKDAYS[ist.getUTCDay()]} ${part}`;
}

export function daysUntilDue(dueDateMs: number, nowMs: number): number {
  return daysBetween(istDateIso(nowMs), istDateIso(dueDateMs));
}

export type HomeCategoryBar = {
  /** null = uncategorised spend. */
  categoryId: string | null;
  spentMinor: number;
  capMinor: number | null;
};

export type HomeMonth = {
  totalMinor: number;
  refundsMinor: number;
  bars: HomeCategoryBar[];
  moreCount: number;
  moreMinor: number;
};

export const HOME_BAR_LIMIT: number = 6;

/** This calendar month in IST. Refund and cashback credits are shown separately, not as a negative bar. */
export function homeMonth(
  rows: readonly SyncTransaction[],
  budgets: readonly { categoryId: string; amountMinor: number }[],
  nowMs: number
): HomeMonth {
  const { startMs, endMs } = currentMonthBounds(new Date(nowMs));
  const capById: Map<string, number> = new Map(budgets.map((b) => [b.categoryId, b.amountMinor]));
  const spends: CategorySpend[] = sumSpendByCategory(rows, startMs, endMs).filter((s) => s.amountMinor > 0);
  const bars: HomeCategoryBar[] = spends.map((s) => ({
    categoryId: s.categoryId === "uncategorized" ? null : s.categoryId,
    spentMinor: s.amountMinor,
    capMinor: capById.get(s.categoryId) ?? null,
  }));
  const shown: HomeCategoryBar[] = bars.slice(0, HOME_BAR_LIMIT);
  const rest: HomeCategoryBar[] = bars.slice(HOME_BAR_LIMIT);
  let refundsMinor: number = 0;
  for (const row of rows) {
    if (row.occurredAtEpochMs < startMs || row.occurredAtEpochMs >= endMs) continue;
    const kind = spendKindOf(row);
    if (kind === "refund" || kind === "cashback") refundsMinor += row.amountMinor;
  }
  return {
    totalMinor: monthlyBurn(rows, startMs, endMs),
    refundsMinor,
    bars: shown,
    moreCount: rest.length,
    moreMinor: rest.reduce((sum, bar) => sum + bar.spentMinor, 0),
  };
}

export type HomeDues = {
  /** Sum of unpaid balances (outstanding, not the full bill) across cards. */
  totalOutstandingMinor: number;
  cardCount: number;
  /** The earliest unpaid bill; null when nothing is unpaid. */
  hero: DueTimelineItem | null;
  /** Every other unpaid bill, earliest first. */
  others: DueTimelineItem[];
};

export function homeDues(
  statements: readonly SyncStatement[],
  accounts: readonly SyncAccount[],
  nowMs: number
): HomeDues {
  const unpaid: DueTimelineItem[] = buildDueTimeline(statements, accounts, nowMs)
    .filter((group) => group.id !== "paid")
    .flatMap((group) => group.items)
    .filter((item) => item.outstandingMinor > 0);
  const accountIds: Set<string> = new Set(unpaid.map((item) => item.statement.accountId));
  return {
    totalOutstandingMinor: unpaid.reduce((sum, item) => sum + item.outstandingMinor, 0),
    cardCount: accountIds.size,
    hero: unpaid[0] ?? null,
    others: unpaid.slice(1),
  };
}

export type HomeInsightInput = {
  rows: readonly SyncTransaction[];
  budgets: InsightContext["budgets"];
  statements: readonly SyncStatement[];
  accounts: readonly SyncAccount[];
};

export type HomeWhatChanged = {
  /** Current period minus the same number of days last month, in paise (positive = more). */
  deltaMinor: number;
  insights: Insight[];
};

/** Same engine as the Overview insight strip (Combined scope), capped by pickInsights. */
export function homeWhatChanged(input: HomeInsightInput, nowMs: number): HomeWhatChanged {
  const period = currentMonth(nowMs);
  const previous = previousEquivalent(period);
  const basis: ComparisonBasis = { kind: "single", period: previous };
  const result = compareSpend(input.rows, period, basis, nowMs, true, false);
  const { startMs, endMs } = currentMonthBounds(new Date(nowMs));
  const bridge = computeBridge(input.rows, startMs, endMs, false);
  const insights: Insight[] = pickInsights(input.rows, period, result, bridge, nowMs, false, {
    budgets: input.budgets,
    statements: input.statements,
    accounts: input.accounts,
    scopeAccountId: null,
    scopeAccountIds: null,
    comparisonPeriods: [previous],
  });
  return { deltaMinor: result.deltaMinor, insights };
}

export type IstDateParts = {
  year: number;
  weekday: string;
  day: number;
  monthIndex: number;
  monthName: string;
};

export function istDateParts(nowMs: number): IstDateParts {
  const ist: Date = new Date(nowMs + IST_OFFSET_MS);
  const monthIndex: number = ist.getUTCMonth();
  return {
    year: ist.getUTCFullYear(),
    weekday: WEEKDAYS[ist.getUTCDay()],
    day: ist.getUTCDate(),
    monthIndex,
    monthName: MONTHS[monthIndex],
  };
}

/** "2026-12", the route value for the Month screen. */
export function istYearMonthValue(nowMs: number): string {
  const { year, monthIndex } = istDateParts(nowMs);
  return `${year}-${String(monthIndex + 1).padStart(2, "0")}`;
}

export function monthNameOf(nowMs: number): string {
  return istDateParts(nowMs).monthName;
}

export function previousMonthNameOf(nowMs: number): string {
  return MONTHS[(istDateParts(nowMs).monthIndex + MONTHS.length - 1) % MONTHS.length];
}

/** Day and month of an epoch in IST, e.g. "28 December" (full) or "28 Dec" (short). */
export function istDayMonth(epochMs: number, short: boolean = false): string {
  const { day, monthName } = istDateParts(epochMs);
  return `${day} ${short ? monthName.slice(0, 3) : monthName}`;
}

/** Spend on one card after its statement date, in paise. */
export function spendSinceMinor(rows: readonly SyncTransaction[], accountId: string, sinceMs: number): number {
  return rows
    .filter((row) => row.accountId === accountId && row.occurredAtEpochMs > sinceMs)
    .reduce((sum, row) => sum + Math.max(0, spendContributionMinor(row)), 0);
}
