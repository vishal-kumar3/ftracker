import type { SyncTransaction } from "../api/types";
import { istDayStartMs, spendKindOf } from "./aggregates";
import type { SpendBridge } from "./spendBridge";
import {
  addDays,
  daysBetween,
  istDateIso,
  merchantKey,
  type SpendComparisonResult,
  type SpendPeriod,
} from "./spendComparison";

export type InsightKind = "change" | "one_off" | "new_habit" | "recurring";

/**
 * One line of the insight strip (mirrors the phone's `Insight`). Amounts are positive paise except `change`,
 * which is signed. `rowIds` are the transactions behind it; `dateMs` is the next expected day for `recurring`
 * and the largest row's day for `one_off`.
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
};

export const MAX_INSIGHTS = 5;
const MAX_NEW_HABITS = 2;
const NEW_HABIT_MIN_ROWS = 3;
const RECURRING_MIN_OCCURRENCES = 3;
const RECURRING_LOOKAHEAD_DAYS = 7;
const UNKNOWN = "unknown";

/** Cadence in days, with the inclusive gap range every gap must fall in. */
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
 * Picks 3-5 insights in priority order: change with cause, one-offs, new habits (up to 2), upcoming recurring.
 * `rows` must already be scoped (`scopeRows`). A kind with nothing to say is skipped, so the list can be empty.
 */
export function pickInsights(
  rows: readonly SyncTransaction[],
  period: SpendPeriod,
  result: SpendComparisonResult,
  bridge: SpendBridge,
  nowMs: number,
  hideInvestments: boolean = false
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
  out.push(...pickNewHabits(inWindow, result));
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

function pickNewHabits(inWindow: readonly SyncTransaction[], result: SpendComparisonResult): Insight[] {
  return [...groupByMerchant(inWindow)]
    .filter(([key, group]) => key !== UNKNOWN && group.length >= NEW_HABIT_MIN_ROWS && (result.comparison.byMerchant.get(key) ?? 0) === 0)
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

/** A merchant seen on 3+ days whose every gap fits one cadence, and whose next expected day is within a week. */
function pickRecurring(spends: readonly SyncTransaction[], today: string, nowMs: number): Insight | null {
  const found: Insight[] = [];
  for (const [key, group] of groupByMerchant(spends.filter((r) => r.occurredAtEpochMs <= nowMs))) {
    if (key === UNKNOWN) continue;
    const perDay = new Map<string, SyncTransaction>();
    for (const row of group) perDay.set(istDateIso(row.occurredAtEpochMs), row);
    const days: string[] = [...perDay.keys()].sort();
    if (days.length < RECURRING_MIN_OCCURRENCES) continue;
    const gaps: number[] = days.slice(1).map((d, i) => daysBetween(days[i], d));
    const cadence = CADENCES.find(([, lo, hi]) => gaps.every((g) => g >= lo && g <= hi));
    if (!cadence) continue;
    const next: string = addDays(days[days.length - 1], cadence[0]);
    const away: number = daysBetween(today, next);
    if (away < 0 || away > RECURRING_LOOKAHEAD_DAYS) continue;
    found.push({
      kind: "recurring",
      merchantKey: key,
      amountMinor: perDay.get(days[days.length - 1])!.amountMinor,
      causeMinor: 0,
      count: days.length,
      cadenceDays: cadence[0],
      dateMs: dayStartMs(next),
      rowIds: days.map((d) => perDay.get(d)!.id),
    });
  }
  found.sort((a, b) => a.dateMs - b.dateMs || (a.merchantKey! < b.merchantKey! ? -1 : 1));
  return found[0] ?? null;
}
