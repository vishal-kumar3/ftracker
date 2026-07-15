import type { SyncAccount } from "../api/types";

export function defaultAccountDisplayName(
  bankCode: string | null,
  kind: string,
  lastDigits: string | null
): string {
  const bank: string = bankCode ?? "Unknown";
  const digits: string = lastDigits !== null ? `••••${lastDigits}` : kind;
  return `${bank} ${digits}`;
}

export function accountNeedsApproval(account: SyncAccount): boolean {
  return account.deletedAtEpochMs === null && !account.isArchived && !account.isApproved;
}
