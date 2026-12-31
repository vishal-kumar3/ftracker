import type { SyncTransaction } from "../api/types";
import {
  daysInMonth,
  debitBucket,
  monthBounds,
  spendContributionMinor,
  spendKindOf,
  type CategorySpend,
} from "./aggregates";
import { DAY_MS, istDayOfMonth, shiftMonthKey } from "../spends/istTime";

export type ChangeRow = {
  /** Null for spends with no category. */
  categoryId: string | null;
  currentMinor: number;
  previousMinor: number;
  changeMinor: number;
};

/** Category totals for two windows, biggest movers first. Refunds net against their category, as in the phone. */
export function categoryChanges(current: readonly CategorySpend[], previous: readonly CategorySpend[]): ChangeRow[] {
  const toKey = (id: string): string | null => (id === "uncategorized" ? null : id);
  const currentMap = new Map<string | null, number>(current.map((row) => [toKey(row.categoryId), row.amountMinor]));
  const previousMap = new Map<string | null, number>(previous.map((row) => [toKey(row.categoryId), row.amountMinor]));
  const keys = new Set<string | null>([...currentMap.keys(), ...previousMap.keys()]);
  return [...keys]
    .map((categoryId): ChangeRow => {
      const currentMinor: number = currentMap.get(categoryId) ?? 0;
      const previousMinor: number = previousMap.get(categoryId) ?? 0;
      return { categoryId, currentMinor, previousMinor, changeMinor: currentMinor - previousMinor };
    })
    .filter((row: ChangeRow): boolean => row.currentMinor !== 0 || row.previousMinor !== 0)
    .sort((a, b) => Math.abs(b.changeMinor) - Math.abs(a.changeMinor) || b.currentMinor - a.currentMinor);
}

export type AddsUp = {
  moneyOutMinor: number;
  ownSavingsMinor: number;
  cardBillsMinor: number;
  investmentsMinor: number;
  /** Money out minus own transfers and card bills, and investments when they are hidden from spend. */
  spentMinor: number;
  /** Refund, cashback and split-payback credits, as a positive amount. */
  refundsMinor: number;
  netSpendMinor: number;
  oneOffMinor: number;
  everydayMinor: number;
};

/** The "How this month adds up" breakdown. Its net spend equals `monthlyBurn` with the same `hideInvestments`. */
export function addsUp(
  rows: readonly SyncTransaction[],
  startMs: number,
  endMs: number,
  hideInvestments: boolean = false,
): AddsUp {
  let moneyOut: number = 0;
  let ownSavings: number = 0;
  let cardBills: number = 0;
  let investments: number = 0;
  let refunds: number = 0;
  let oneOff: number = 0;
  for (const row of rows) {
    if (row.deletedAtEpochMs !== null || row.isPossibleDuplicate === true) continue;
    if (row.occurredAtEpochMs < startMs || row.occurredAtEpochMs >= endMs) continue;
    if (row.type === "DEBIT") {
      moneyOut += row.amountMinor;
      const bucket = debitBucket(row);
      if (bucket === "own_transfer") ownSavings += row.amountMinor;
      else if (bucket === "bill_payment") cardBills += row.amountMinor;
      else if (bucket === "investment") investments += row.amountMinor;
      if (spendKindOf(row) === "gross" && (row.tags ?? []).includes("one_off")) oneOff += row.amountMinor;
    } else if (row.type === "CREDIT") {
      const kind = spendKindOf(row);
      if (kind === "refund" || kind === "cashback" || kind === "split_payback") refunds += row.amountMinor;
    }
  }
  const spent: number = moneyOut - ownSavings - cardBills - (hideInvestments ? investments : 0);
  const netSpend: number = spent - refunds;
  return {
    moneyOutMinor: moneyOut,
    ownSavingsMinor: ownSavings,
    cardBillsMinor: cardBills,
    investmentsMinor: investments,
    spentMinor: spent,
    refundsMinor: refunds,
    netSpendMinor: netSpend,
    oneOffMinor: oneOff,
    everydayMinor: netSpend - oneOff,
  };
}

export type ComparisonWindows = {
  current: { startMs: number; endMs: number };
  previous: { startMs: number; endMs: number };
};

export type CompareWith = "month_before" | "same_month_last_year";

/**
 * Windows for the viewed month against a comparison month. With `sameDays`, the comparison covers only as many
 * days as the viewed month has so far (today's IST day-of-month for the current month).
 */
export function comparisonWindows(
  monthKey: string,
  compareWith: CompareWith,
  sameDays: boolean,
  nowMs: number,
  currentMonthKey: string,
): ComparisonWindows {
  const [year, month] = monthKey.split("-").map(Number);
  const view = monthBounds(year, month - 1);
  const compareKey: string = compareWith === "month_before" ? shiftMonthKey(monthKey, -1) : `${year - 1}-${monthKey.slice(5)}`;
  const [cYear, cMonth] = compareKey.split("-").map(Number);
  const other = monthBounds(cYear, cMonth - 1);
  const elapsedDays: number = monthKey === currentMonthKey ? istDayOfMonth(nowMs) : daysInMonth(year, month - 1);
  const compareDays: number = sameDays ? Math.min(elapsedDays, daysInMonth(cYear, cMonth - 1)) : daysInMonth(cYear, cMonth - 1);
  return {
    current: { startMs: view.startMs, endMs: view.startMs + elapsedDays * DAY_MS },
    previous: { startMs: other.startMs, endMs: other.startMs + compareDays * DAY_MS },
  };
}

/** Net spend per IST day, as a running total from day 1 of the window. */
export function cumulativeByDay(rows: readonly SyncTransaction[], startMs: number, days: number): number[] {
  const perDay: number[] = new Array<number>(days).fill(0);
  for (const row of rows) {
    const index: number = Math.floor((row.occurredAtEpochMs - startMs) / DAY_MS);
    if (index < 0 || index >= days) continue;
    perDay[index] += spendContributionMinor(row);
  }
  let running: number = 0;
  return perDay.map((amount: number): number => (running += amount));
}

/** Index of the first day the running total goes over the budget, or null. */
export function firstOverBudgetDay(cumulative: readonly number[], budgetMinor: number | null): number | null {
  if (budgetMinor === null || budgetMinor <= 0) return null;
  const index: number = cumulative.findIndex((value: number): boolean => value > budgetMinor);
  return index < 0 ? null : index;
}
