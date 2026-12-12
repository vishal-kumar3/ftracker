import type {
  SyncAccount,
  SyncRewardEntry,
  SyncStatement,
  SyncStatementSummary,
  SyncTransaction,
} from "../api/types";
import { currentMonthBounds, istDayStartMs, spendContributionMinor, spendKindOf } from "./aggregates";
import { statementDayOf } from "./cardCycles";
import { periodLabel } from "./spendChoice";
import { currentCycle, currentMonth, type SpendPeriod } from "./spendComparison";

export type CardStackRow = {
  account: SyncAccount;
  outstandingMinor: number | null;
  availableMinor: number | null;
  utilizationPct: number | null;
  /** The card's target when it applies (credit card with a limit, target on), else null. Phone: AccountMetrics. */
  utilizationTargetPercent: number | null;
  isAboveUtilizationTarget: boolean;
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
      row.accountId !== account.id ||
      row.type !== "DEBIT" ||
      spendContributionMinor(row) <= 0 ||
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
    if (row.accountId !== accountId || row.occurredAtEpochMs < startMs || row.occurredAtEpochMs >= endMs) {
      continue;
    }
    total += spendContributionMinor(row);
  }
  return Math.max(0, total);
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

export const DEFAULT_UTILIZATION_TARGET_PERCENT = 30;

/** Exact (not the rounded percent): used × 100 ≥ limit × target. Phone: `UtilizationTarget.isAbove`. */
export function isAboveUtilizationTargetMinor(usedMinor: number, creditLimitMinor: number, targetPercent: number): boolean {
  if (creditLimitMinor <= 0 || targetPercent < 1 || targetPercent > 100) return false;
  return usedMinor * 100 >= creditLimitMinor * targetPercent;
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
      let utilizationTargetPercent: number | null = null;
      let isAboveUtilizationTarget = false;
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
        const target: number = account.utilizationTargetPercent ?? DEFAULT_UTILIZATION_TARGET_PERCENT;
        if (target > 0 && target <= 100) {
          utilizationTargetPercent = target;
          isAboveUtilizationTarget = isAboveUtilizationTargetMinor(credit.usedMinor, account.creditLimitMinor, target);
        }
      }
      return {
        account,
        outstandingMinor: due.outstandingMinor,
        availableMinor,
        utilizationPct,
        utilizationTargetPercent,
        isAboveUtilizationTarget,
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

// --- rewards (mirrors the phone's RewardsSummary; shared fixture rewards.fixture.json) ---

export type CardRewards = {
  accountId: string;
  eligibleSpendMinor: number;
  cashbackMinor: number;
  pointsEarned: number;
  pointsRedeemed: number;
  pointsExpired: number;
  /** Latest BALANCE snapshot plus net entries after it; null when the card has no entries at all. */
  pointsBalance: number | null;
  /** Null while the card has no value per point. */
  earnedValueMinor: number | null;
  balanceValueMinor: number | null;
  /** (cashback + earned points value) / eligible spend in basis points; null with no eligible spend. */
  returnRateBps: number | null;
};

export type CombinedRewards = {
  eligibleSpendMinor: number;
  cashbackMinor: number;
  /** Only cards with a value per point; points are never summed across cards. */
  earnedValueMinor: number;
  cardsWithoutValue: number;
  returnRateBps: number | null;
};

/** points × milli-rupees per point = paise / 10, floored to a whole paisa. */
export function pointsValueMinor(points: number, milliRupeesPerPoint: number): number {
  return Math.floor((points * milliRupeesPerPoint) / 10);
}

function rateBps(numeratorMinor: number, eligibleMinor: number): number | null {
  return eligibleMinor <= 0 ? null : Math.floor((numeratorMinor * 10_000) / eligibleMinor);
}

/** Latest BALANCE snapshot at or before nowMs, plus net movements after it; never below zero. */
export function rewardBalanceAt(entries: readonly SyncRewardEntry[], nowMs: number): number | null {
  const live = entries.filter((e) => e.occurredAtEpochMs <= nowMs);
  if (live.length === 0) {
    return null;
  }
  let snapshot: SyncRewardEntry | null = null;
  for (const e of live) {
    if (e.kind === "BALANCE" && (snapshot === null || e.occurredAtEpochMs > snapshot.occurredAtEpochMs)) {
      snapshot = e;
    }
  }
  let total: number = snapshot?.points ?? 0;
  for (const e of live) {
    if (e.kind === "BALANCE" || (snapshot !== null && e.occurredAtEpochMs <= snapshot.occurredAtEpochMs)) {
      continue;
    }
    total += e.kind === "EARNED" ? e.points : -e.points;
  }
  return Math.max(0, total);
}

export function cardRewards(
  account: SyncAccount,
  entries: readonly SyncRewardEntry[],
  rows: readonly SyncTransaction[],
  startMs: number,
  endMs: number,
  nowMs: number
): CardRewards {
  let eligible: number = 0;
  let cashback: number = 0;
  for (const row of rows) {
    if (row.accountId !== account.id || row.occurredAtEpochMs < startMs || row.occurredAtEpochMs >= endMs) {
      continue;
    }
    const kind = spendKindOf(row);
    if (kind === "gross") {
      eligible += row.amountMinor;
    } else if (kind === "cashback") {
      cashback += row.amountMinor;
    }
  }
  const mine = entries.filter((e) => e.accountId === account.id && e.deletedAtEpochMs === null);
  const sum = (kind: string): number =>
    mine
      .filter((e) => e.kind === kind && e.occurredAtEpochMs >= startMs && e.occurredAtEpochMs < endMs)
      .reduce((total, e) => total + e.points, 0);
  const earned: number = sum("EARNED");
  const balance: number | null = rewardBalanceAt(mine, nowMs);
  const value: number | null = account.pointValueMilliRupees ?? null;
  const earnedValue: number | null = value === null ? null : pointsValueMinor(earned, value);
  return {
    accountId: account.id,
    eligibleSpendMinor: eligible,
    cashbackMinor: cashback,
    pointsEarned: earned,
    pointsRedeemed: sum("REDEEMED"),
    pointsExpired: sum("EXPIRED"),
    pointsBalance: balance,
    earnedValueMinor: earnedValue,
    balanceValueMinor: balance !== null && value !== null ? pointsValueMinor(balance, value) : null,
    returnRateBps: rateBps(cashback + (earnedValue ?? 0), eligible),
  };
}

export function combineRewards(cards: readonly CardRewards[]): CombinedRewards {
  const eligible: number = cards.reduce((t, c) => t + c.eligibleSpendMinor, 0);
  const cashback: number = cards.reduce((t, c) => t + c.cashbackMinor, 0);
  const value: number = cards.reduce((t, c) => t + (c.earnedValueMinor ?? 0), 0);
  return {
    eligibleSpendMinor: eligible,
    cashbackMinor: cashback,
    earnedValueMinor: value,
    cardsWithoutValue: cards.filter((c) => c.earnedValueMinor === null && c.pointsEarned > 0).length,
    returnRateBps: rateBps(cashback + value, eligible),
  };
}

/** "3.5" for 350 bps, one decimal (same as Kotlin "%.1f".format(bps / 100.0)). */
export function formatRatePct(bps: number): string {
  return (bps / 100).toFixed(1);
}

/** Parses a rupees-per-point input ("0.25") to milli-rupees; "" = clear (null); invalid = undefined. */
export function parsePointValueInput(text: string): number | null | undefined {
  const t: string = text.trim();
  if (t === "") {
    return null;
  }
  if (!/^\d+(\.\d{1,3})?$/.test(t)) {
    return undefined;
  }
  const [whole, frac = ""] = t.split(".");
  const milli: number = Number(whole) * 1000 + Number(frac.padEnd(3, "0"));
  return milli >= 1 && milli <= 100_000 ? milli : undefined;
}

function isoStartMs(iso: string): number {
  const [y, m, d] = iso.split("-").map(Number);
  return istDayStartMs(y, m - 1, d);
}

/** This card cycle when the statement day is known, else the IST calendar month; label reads "this cycle 5 Nov–4 Dec" / "this month". */
export function rewardsPeriod(
  account: SyncAccount,
  statements: readonly SyncStatement[],
  nowMs: number
): { startMs: number; endMs: number; label: string } {
  const day: number | null = statementDayOf(account, statements);
  const period: SpendPeriod = day === null ? currentMonth(nowMs) : currentCycle(day, nowMs);
  return {
    startMs: isoStartMs(period.startDate),
    endMs: isoStartMs(period.endDateExclusive),
    label: day === null ? "this month" : `this ${periodLabel(period, nowMs)}`,
  };
}

/** IST calendar month across live, approved, unarchived credit cards. */
export function combinedRewardsThisMonth(
  accounts: readonly SyncAccount[],
  entries: readonly SyncRewardEntry[],
  rows: readonly SyncTransaction[],
  nowMs: number
): CombinedRewards {
  const { startMs, endMs } = currentMonthBounds(new Date(nowMs));
  return combineRewards(
    accounts
      .filter((a) => a.kind === "CREDIT_CARD" && a.deletedAtEpochMs === null && !a.isArchived && a.isApproved)
      .map((a) => cardRewards(a, entries, rows, startMs, endMs, nowMs))
  );
}

// --- statement cost (mirrors the phone's StatementSummaries.costOf; fixture rewards.fixture.json statementCosts) ---

export type StatementCost = {
  /** Interest + fees + GST that the statement prints; null when it prints none of them. */
  costMinor: number | null;
  /** Cashback + points value; null when neither is known. */
  rewardsMinor: number | null;
  /** Points were earned but the card has no value per point, so they are left out of rewardsMinor. */
  hasUnvaluedPoints: boolean;
};

type StatementFigures = Pick<
  SyncStatementSummary,
  "cashbackMinor" | "pointsEarned" | "interestMinor" | "feesMinor" | "gstMinor"
>;

export function statementCost(
  summary: StatementFigures,
  pointValueMilliRupees: number | null | undefined
): StatementCost {
  const charges: number[] = [summary.interestMinor, summary.feesMinor, summary.gstMinor].filter(
    (v): v is number => v !== null
  );
  const points: number = summary.pointsEarned ?? 0;
  const value: number | null = pointValueMilliRupees ?? null;
  const pointsValue: number | null = points > 0 && value !== null ? pointsValueMinor(points, value) : null;
  const rewardsMinor: number | null =
    summary.cashbackMinor === null && pointsValue === null
      ? null
      : (summary.cashbackMinor ?? 0) + (pointsValue ?? 0);
  return {
    costMinor: charges.length === 0 ? null : charges.reduce((a, b) => a + b, 0),
    rewardsMinor,
    hasUnvaluedPoints: points > 0 && value === null,
  };
}

/** The statement with the latest period end for this card, or null. */
export function latestStatementSummary(
  accountId: string,
  summaries: readonly SyncStatementSummary[]
): SyncStatementSummary | null {
  let latest: SyncStatementSummary | null = null;
  for (const s of summaries) {
    if (s.accountId === accountId && (latest === null || s.periodEndEpochMs > latest.periodEndEpochMs)) {
      latest = s;
    }
  }
  return latest;
}
