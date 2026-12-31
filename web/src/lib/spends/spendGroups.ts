import type { SyncTransaction } from "../api/types";
import { spendContributionMinor } from "../analytics/aggregates";
import { istDateKey, istDayLabel } from "./istTime";

export type DayGroup = {
  key: string;
  label: string;
  /** Net spend for the day: debits minus refunds, cashback and split payback. */
  netMinor: number;
  rows: SyncTransaction[];
};

/** Rows must already be newest first (`ledger.activeRows`). */
export function groupByDay(rows: readonly SyncTransaction[], nowMs: number): DayGroup[] {
  const groups: DayGroup[] = [];
  let current: DayGroup | null = null;
  for (const row of rows) {
    const key: string = istDateKey(row.occurredAtEpochMs);
    if (current === null || current.key !== key) {
      current = { key, label: istDayLabel(row.occurredAtEpochMs, nowMs), netMinor: 0, rows: [] };
      groups.push(current);
    }
    current.rows.push(row);
    current.netMinor += spendContributionMinor(row);
  }
  return groups;
}
