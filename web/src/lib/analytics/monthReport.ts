import type { SyncTransaction } from "../api/types";
import { spendContributionMinor } from "./aggregates";
import { DAY_MS } from "../spends/istTime";

export type CauseRow<K> = {
  key: K;
  currentMinor: number;
  previousMinor: number;
  changeMinor: number;
};

/** Every category or merchant in either period, biggest movers first (the phone's full cause list). */
export function causeRows<K>(current: ReadonlyMap<K, number>, previous: ReadonlyMap<K, number>): CauseRow<K>[] {
  return [...new Set<K>([...current.keys(), ...previous.keys()])]
    .map((key: K): CauseRow<K> => {
      const currentMinor: number = current.get(key) ?? 0;
      const previousMinor: number = previous.get(key) ?? 0;
      return { key, currentMinor, previousMinor, changeMinor: currentMinor - previousMinor };
    })
    .filter((row) => row.currentMinor !== 0 || row.previousMinor !== 0)
    .sort((a, b) => Math.abs(b.changeMinor) - Math.abs(a.changeMinor) || b.currentMinor - a.currentMinor);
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
