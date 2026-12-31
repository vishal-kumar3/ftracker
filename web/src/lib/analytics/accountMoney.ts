import type { SyncTransaction } from "../api/types";

export type MoneyInOut = { inMinor: number; outMinor: number };

/**
 * Money that came into and went out of one bank account in [startMs, endMs).
 * Possible duplicates and deleted rows are left out, as on the Overview totals.
 */
export function bankMoneyInOut(rows: readonly SyncTransaction[], startMs: number, endMs: number): MoneyInOut {
  let inMinor: number = 0;
  let outMinor: number = 0;
  for (const row of rows) {
    if (row.deletedAtEpochMs !== null || row.isPossibleDuplicate === true) {
      continue;
    }
    if (row.occurredAtEpochMs < startMs || row.occurredAtEpochMs >= endMs) {
      continue;
    }
    if (row.type === "CREDIT") {
      inMinor += row.amountMinor;
    } else if (row.type === "DEBIT") {
      outMinor += row.amountMinor;
    }
  }
  return { inMinor, outMinor };
}
