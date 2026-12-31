import { currentMonthBounds, spendContributionMinor, spendKindOf } from "../analytics/aggregates";
import type { SyncAccount, SyncCounterparty, SyncTransaction } from "../api/types";

export const PAYEE_NAME_MAX: number = 60;
const UPI_ID: RegExp = /^[^\s@]+@[^\s@]+$/;

export type PayeeStats = {
  spendCount: number;
  monthSpendCount: number;
  totalMinor: number;
  lastAtEpochMs: number | null;
};

/** Accounts the phone offers as "This is me" for a UPI ID. */
export function ownUpiAccounts(accounts: readonly SyncAccount[]): SyncAccount[] {
  return accounts.filter(
    (row) => (row.kind === "BANK" || row.kind === "DEBIT_CARD") && row.isApproved && !row.isArchived && (row.isOwnAccount ?? true),
  );
}

export function payeeNameError(raw: string): string | null {
  const length: number = raw.trim().length;
  return length >= 1 && length <= PAYEE_NAME_MAX ? null : `Use 1 to ${PAYEE_NAME_MAX} letters.`;
}

export function upiIdError(raw: string): string | null {
  const trimmed: string = raw.trim();
  return UPI_ID.test(trimmed) && trimmed.length <= 100 ? null : "Enter a UPI ID like name@bank.";
}

export function splitError(selectedCount: number, newName: string): string | null {
  if (selectedCount === 0) {
    return "Pick at least one identifier to move.";
  }
  return payeeNameError(newName);
}

/** Phone-owned own accounts cannot be edited or merged here. */
export function isEditablePayee(payee: Pick<SyncCounterparty, "kind">): boolean {
  return payee.kind !== "OWN_ACCOUNT";
}

export function merchantLabelOf(identifierType: string): string {
  switch (identifierType) {
    case "VPA":
      return "UPI ID";
    case "NAME_ALIAS":
      return "Name";
    case "PHONE":
      return "Phone";
    default:
      return identifierType.replaceAll("_", " ").toLowerCase();
  }
}

/** Join targets: any other live, editable payee, by name. */
export function joinTargets(
  payees: readonly SyncCounterparty[],
  fromId: string,
): SyncCounterparty[] {
  return payees
    .filter((row) => row.id !== fromId && row.deletedAtEpochMs === null && isEditablePayee(row))
    .sort((a, b) => a.displayName.localeCompare(b.displayName));
}

export function payeeStats(rows: readonly SyncTransaction[], payeeId: string, now: Date): PayeeStats {
  const bounds = currentMonthBounds(now);
  const stats: PayeeStats = { spendCount: 0, monthSpendCount: 0, totalMinor: 0, lastAtEpochMs: null };
  for (const row of rows) {
    if (row.counterpartyId !== payeeId || spendKindOf(row) === "none") {
      continue;
    }
    stats.spendCount += 1;
    stats.totalMinor += spendContributionMinor(row);
    if (row.occurredAtEpochMs >= bounds.startMs && row.occurredAtEpochMs < bounds.endMs) {
      stats.monthSpendCount += 1;
    }
    if (stats.lastAtEpochMs === null || row.occurredAtEpochMs > stats.lastAtEpochMs) {
      stats.lastAtEpochMs = row.occurredAtEpochMs;
    }
  }
  return stats;
}
