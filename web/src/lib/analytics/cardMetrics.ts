import type { SyncAccount, SyncStatement, SyncTransaction } from "../api/types";
import { currentMonthBounds } from "./aggregates";

export type CardStackRow = {
  account: SyncAccount;
  outstandingMinor: number | null;
  utilizationPct: number | null;
  nextDueEpochMs: number | null;
  nextDueStatus: string | null;
  estimatedRewardsMtdMinor: number;
};

function parseCategoryBps(json: string | null): Map<string, number> {
  if (json === null || json.trim() === "") {
    return new Map();
  }
  try {
    const parsed = JSON.parse(json) as Record<string, number>;
    return new Map(Object.entries(parsed));
  } catch {
    return new Map();
  }
}

/** ponytail: estimated issuer-style rewards only; no live points balance. */
export function estimateRewardsMinor(
  account: SyncAccount,
  rows: readonly SyncTransaction[],
  startMs: number,
  endMs: number
): number {
  const baseBps: number | null = account.rewardBaseBps;
  if (baseBps === null) {
    return 0;
  }
  const overrides = parseCategoryBps(account.rewardCategoryJson);
  let total: number = 0;
  for (const row of rows) {
    if (
      row.deletedAtEpochMs !== null ||
      row.type !== "DEBIT" ||
      row.accountId !== account.id ||
      row.occurredAtEpochMs < startMs ||
      row.occurredAtEpochMs >= endMs
    ) {
      continue;
    }
    const bps: number =
      row.categoryId !== null && overrides.has(row.categoryId)
        ? (overrides.get(row.categoryId) as number)
        : baseBps;
    total += Math.floor((row.amountMinor * bps) / 10000);
  }
  return total;
}

export function outstandingForAccount(
  account: SyncAccount,
  statements: readonly SyncStatement[]
): { outstandingMinor: number | null; nextDueEpochMs: number | null; nextDueStatus: string | null } {
  const open = statements
    .filter(
      (row) =>
        row.deletedAtEpochMs === null &&
        row.accountId === account.id &&
        (row.status === "OPEN" || row.status === "PARTIAL" || row.status === "OVERDUE")
    )
    .sort((a, b) => a.dueDateEpochMs - b.dueDateEpochMs);
  const next = open[0];
  if (next === undefined) {
    return { outstandingMinor: null, nextDueEpochMs: null, nextDueStatus: null };
  }
  return {
    outstandingMinor: Math.max(0, next.totalDueMinor - next.paidMinor),
    nextDueEpochMs: next.dueDateEpochMs,
    nextDueStatus: next.status,
  };
}

export function buildCardStack(
  accounts: readonly SyncAccount[],
  statements: readonly SyncStatement[],
  transactions: readonly SyncTransaction[],
  now: Date = new Date()
): CardStackRow[] {
  const { startMs, endMs } = currentMonthBounds(now);
  return accounts
    .filter((account) => account.deletedAtEpochMs === null && !account.isArchived)
    .map((account) => {
      const due = outstandingForAccount(account, statements);
      let utilizationPct: number | null = null;
      if (
        account.kind === "CREDIT_CARD" &&
        account.creditLimitMinor !== null &&
        account.creditLimitMinor > 0 &&
        due.outstandingMinor !== null
      ) {
        utilizationPct = Math.round((due.outstandingMinor / account.creditLimitMinor) * 100);
      }
      return {
        account,
        outstandingMinor: due.outstandingMinor,
        utilizationPct,
        nextDueEpochMs: due.nextDueEpochMs,
        nextDueStatus: due.nextDueStatus,
        estimatedRewardsMtdMinor: estimateRewardsMinor(account, transactions, startMs, endMs),
      };
    })
    .sort((a, b) => a.account.displayName.localeCompare(b.account.displayName));
}
