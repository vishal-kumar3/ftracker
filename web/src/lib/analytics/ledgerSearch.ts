import type { SyncTransaction } from "../api/types";

/** Case-insensitive merchant / reference / bank match for ledger findability. */
export function matchesLedgerSearch(row: SyncTransaction, query: string): boolean {
  const needle: string = query.trim().toLowerCase();
  if (needle.length === 0) {
    return true;
  }
  const haystack: string = [
    row.merchantName ?? "",
    row.reference ?? "",
    row.sourceBankCode ?? "",
    row.instrumentLastDigits ?? "",
    row.descriptionRaw ?? "",
    row.note ?? "",
    ...(row.tags ?? []),
  ]
    .join(" ")
    .toLowerCase();
  return haystack.includes(needle);
}
