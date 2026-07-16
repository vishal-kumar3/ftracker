import type { SyncAccount, SyncStatement, SyncTransaction } from "../api/types";
import { currentMonthBounds } from "./aggregates";

export type CardStackRow = {
  account: SyncAccount;
  outstandingMinor: number | null;
  availableMinor: number | null;
  utilizationPct: number | null;
  nextDueEpochMs: number | null;
  nextDueStatus: string | null;
  statementDateEpochMs: number | null;
  spendMtdMinor: number;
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

export function spendMtdForAccount(
  accountId: string,
  rows: readonly SyncTransaction[],
  startMs: number,
  endMs: number
): number {
  let total: number = 0;
  for (const row of rows) {
    if (
      row.deletedAtEpochMs !== null ||
      row.type !== "DEBIT" ||
      row.accountId !== accountId ||
      row.occurredAtEpochMs < startMs ||
      row.occurredAtEpochMs >= endMs
    ) {
      continue;
    }
    total += row.amountMinor;
  }
  return total;
}

/** Net card activity: DEBIT increases usage, CREDIT decreases. TRANSFER ignored. */
export function netCardActivityMinor(
  accountId: string,
  rows: readonly SyncTransaction[],
  afterEpochMs: number | null = null
): number {
  let net: number = 0;
  for (const row of rows) {
    if (row.deletedAtEpochMs !== null || row.accountId !== accountId) {
      continue;
    }
    if (afterEpochMs !== null && row.occurredAtEpochMs <= afterEpochMs) {
      continue;
    }
    if (row.type === "DEBIT") {
      net += row.amountMinor;
    } else if (row.type === "CREDIT") {
      net -= row.amountMinor;
    }
  }
  return net;
}

export function latestAvailableBalanceMinor(
  accountId: string,
  rows: readonly SyncTransaction[]
): number | null {
  let latestEpochMs: number = -1;
  let availableMinor: number | null = null;
  for (const row of rows) {
    if (
      row.deletedAtEpochMs !== null ||
      row.accountId !== accountId ||
      row.availableBalanceMinor === null ||
      row.occurredAtEpochMs < latestEpochMs
    ) {
      continue;
    }
    latestEpochMs = row.occurredAtEpochMs;
    availableMinor = row.availableBalanceMinor;
  }
  return availableMinor;
}

export function usedCreditMinor(
  creditLimitMinor: number,
  billedOutstandingMinor: number,
  transactions: readonly SyncTransaction[],
  accountId: string
): { usedMinor: number; availableMinor: number; utilizationPct: number } {
  const reportedAvailable: number | null = latestAvailableBalanceMinor(accountId, transactions);
  if (reportedAvailable !== null) {
    const usedMinor: number = Math.max(0, creditLimitMinor - reportedAvailable);
    return {
      usedMinor,
      availableMinor: Math.max(0, reportedAvailable),
      utilizationPct: Math.round((usedMinor * 100) / creditLimitMinor),
    };
  }
  const txnNet: number = Math.max(0, netCardActivityMinor(accountId, transactions, null));
  const usedMinor: number = Math.max(billedOutstandingMinor, txnNet);
  return {
    usedMinor,
    availableMinor: Math.max(0, creditLimitMinor - usedMinor),
    utilizationPct: Math.round((usedMinor * 100) / creditLimitMinor),
  };
}

export function outstandingForAccount(
  account: SyncAccount,
  statements: readonly SyncStatement[]
): {
  outstandingMinor: number | null;
  nextDueEpochMs: number | null;
  nextDueStatus: string | null;
  statementDateEpochMs: number | null;
} {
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
    return {
      outstandingMinor: null,
      nextDueEpochMs: null,
      nextDueStatus: null,
      statementDateEpochMs: null,
    };
  }
  return {
    outstandingMinor: Math.max(0, next.totalDueMinor - next.paidMinor),
    nextDueEpochMs: next.dueDateEpochMs,
    nextDueStatus: next.status,
    statementDateEpochMs: next.statementDateEpochMs,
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
      let availableMinor: number | null = null;
      if (
        account.kind === "CREDIT_CARD" &&
        account.creditLimitMinor !== null &&
        account.creditLimitMinor > 0
      ) {
        const billed: number = due.outstandingMinor ?? 0;
        const credit = usedCreditMinor(
          account.creditLimitMinor,
          billed,
          transactions,
          account.id
        );
        utilizationPct = credit.utilizationPct;
        availableMinor = credit.availableMinor;
      }
      return {
        account,
        outstandingMinor: due.outstandingMinor,
        availableMinor,
        utilizationPct,
        nextDueEpochMs: due.nextDueEpochMs,
        nextDueStatus: due.nextDueStatus,
        statementDateEpochMs: due.statementDateEpochMs,
        spendMtdMinor: spendMtdForAccount(account.id, transactions, startMs, endMs),
        estimatedRewardsMtdMinor: estimateRewardsMinor(account, transactions, startMs, endMs),
      };
    })
    .sort((a, b) => compareCardAttention(a, b));
}

/** Overdue / high usage first so Overview surfaces decisions before quiet cards. */
export function compareCardAttention(a: CardStackRow, b: CardStackRow): number {
  const rank = (row: CardStackRow): number => {
    if (row.nextDueStatus === "OVERDUE") {
      return 0;
    }
    if (row.utilizationPct !== null && row.utilizationPct >= 90) {
      return 1;
    }
    if (row.nextDueStatus === "OPEN" || row.nextDueStatus === "PARTIAL") {
      return 2;
    }
    if (row.utilizationPct !== null && row.utilizationPct >= 70) {
      return 3;
    }
    return 4;
  };
  const byRank: number = rank(a) - rank(b);
  if (byRank !== 0) {
    return byRank;
  }
  const aDue: number = a.nextDueEpochMs ?? Number.MAX_SAFE_INTEGER;
  const bDue: number = b.nextDueEpochMs ?? Number.MAX_SAFE_INTEGER;
  if (aDue !== bDue) {
    return aDue - bDue;
  }
  return a.account.displayName.localeCompare(b.account.displayName);
}

export function totalOutstandingMinor(rows: readonly CardStackRow[]): number {
  return rows.reduce((sum, row) => sum + (row.outstandingMinor ?? 0), 0);
}
