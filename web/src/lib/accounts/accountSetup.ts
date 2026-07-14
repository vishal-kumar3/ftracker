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

export function accountNeedsSetup(account: SyncAccount): boolean {
  if (account.deletedAtEpochMs !== null || account.isArchived) {
    return false;
  }
  return (
    account.displayName ===
    defaultAccountDisplayName(account.bankCode, account.kind, account.lastDigits)
  );
}
