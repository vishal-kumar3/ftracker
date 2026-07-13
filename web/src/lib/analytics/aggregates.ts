import type { SyncTransaction } from "../api/types";
import { formatInrMajor } from "../format/money";
import { labelCategory } from "../categories";

export type CategorySpend = {
  categoryId: string;
  amountMinor: number;
};

export type MonthBounds = {
  startMs: number;
  endMs: number;
};

export function monthBounds(year: number, monthIndex: number): MonthBounds {
  const startMs: number = new Date(year, monthIndex, 1).getTime();
  const endMs: number = new Date(year, monthIndex + 1, 1).getTime();
  return { startMs, endMs };
}

export function currentMonthBounds(now: Date = new Date()): MonthBounds {
  return monthBounds(now.getFullYear(), now.getMonth());
}

export function previousMonthBounds(now: Date = new Date()): MonthBounds {
  return monthBounds(now.getFullYear(), now.getMonth() - 1);
}

function isActiveDebitInRange(
  row: SyncTransaction,
  startMs: number,
  endMs: number
): boolean {
  return (
    row.deletedAtEpochMs === null &&
    row.type === "DEBIT" &&
    row.occurredAtEpochMs >= startMs &&
    row.occurredAtEpochMs < endMs
  );
}

export function monthlyBurn(
  rows: readonly SyncTransaction[],
  startMs: number,
  endMs: number
): number {
  let total: number = 0;
  for (const row of rows) {
    if (isActiveDebitInRange(row, startMs, endMs)) {
      total += row.amountMinor;
    }
  }
  return total;
}

export function sumSpendByCategory(
  rows: readonly SyncTransaction[],
  startMs: number,
  endMs: number
): CategorySpend[] {
  const totals = new Map<string, number>();
  for (const row of rows) {
    if (!isActiveDebitInRange(row, startMs, endMs)) {
      continue;
    }
    const key: string = row.categoryId ?? "uncategorized";
    totals.set(key, (totals.get(key) ?? 0) + row.amountMinor);
  }
  return [...totals.entries()]
    .map(([categoryId, amountMinor]) => ({ categoryId, amountMinor }))
    .sort((a, b) => b.amountMinor - a.amountMinor);
}

export function categoryTakeaway(spends: readonly CategorySpend[]): string {
  if (spends.length === 0) {
    return "No debit spend in this period.";
  }
  const top: CategorySpend = spends[0];
  const total: number = spends.reduce((sum, item) => sum + item.amountMinor, 0);
  const pct: number = total === 0 ? 0 : Math.round((top.amountMinor / total) * 100);
  return `${formatInrMajor(top.amountMinor)} on ${labelCategory(top.categoryId)} (${pct}% of spend)`;
}

export function percentChange(current: number, previous: number): number | null {
  if (previous === 0) {
    return current === 0 ? 0 : null;
  }
  return Math.round(((current - previous) / previous) * 100);
}
