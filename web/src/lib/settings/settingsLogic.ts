import type { CsvImportResult } from "../api/parity/data";
import { MAX_CSV_IMPORT_BYTES } from "../api/parity/data";
import type { DueTimelineGroup, DueTimelineItem } from "../analytics/dueTimeline";

/** Data rows in a ledger or card-bill CSV. The phone writes one record per line, so the header is the only extra line. */
export function csvDataRowCount(csv: string): number {
  const lines: string[] = csv.split(/\r?\n/).filter((line: string) => line.trim() !== "");
  return Math.max(0, lines.length - 1);
}

export function importSizeError(sizeBytes: number): string | null {
  return sizeBytes > MAX_CSV_IMPORT_BYTES
    ? "This file is over the phone's 10 MB import limit. Nothing was changed."
    : null;
}

export function importTotals(result: CsvImportResult): { added: number; alreadyHere: number } {
  return {
    added: result.insertedTransactions + result.insertedUnmatchedAlerts,
    alreadyHere: result.skippedTransactions + result.skippedUnmatchedAlerts,
  };
}

/** Unpaid card bills in timeline order (overdue, due soon, later), capped at `limit`. */
export function upcomingBills(groups: readonly DueTimelineGroup[], limit: number): DueTimelineItem[] {
  return groups
    .filter((group: DueTimelineGroup) => group.id !== "paid")
    .flatMap((group: DueTimelineGroup) => group.items)
    .filter((item: DueTimelineItem) => item.outstandingMinor > 0)
    .slice(0, limit);
}
