import type { SyncTransaction } from "../api/types";
import { formatInrMajor } from "../format/money";
import { labelCategory } from "../categories";

export type CategorySpend = {
  categoryId: string;
  amountMinor: number;
};

export type MonthBounds = {
  startMs: number;
  endMs: number;
};

/** Asia/Kolkata is fixed +05:30 with no DST, so IST month math is UTC math shifted by the offset. */
const IST_OFFSET_MS: number = 330 * 60 * 1000;

export function istYearMonth(now: Date): { year: number; monthIndex: number } {
  const ist = new Date(now.getTime() + IST_OFFSET_MS);
  return { year: ist.getUTCFullYear(), monthIndex: ist.getUTCMonth() };
}

/** Epoch ms of 00:00 IST on the given day; day/month may overflow (Date.UTC normalises). */
export function istDayStartMs(year: number, monthIndex: number, day: number): number {
  return Date.UTC(year, monthIndex, day) - IST_OFFSET_MS;
}

/** IST calendar month `[startMs, endMs)`; monthIndex may overflow (Date.UTC normalises). */
export function monthBounds(year: number, monthIndex: number): MonthBounds {
  return {
    startMs: Date.UTC(year, monthIndex, 1) - IST_OFFSET_MS,
    endMs: Date.UTC(year, monthIndex + 1, 1) - IST_OFFSET_MS,
  };
}

export function currentMonthBounds(now: Date = new Date()): MonthBounds {
  const { year, monthIndex } = istYearMonth(now);
  return monthBounds(year, monthIndex);
}

export function previousMonthBounds(now: Date = new Date()): MonthBounds {
  const { year, monthIndex } = istYearMonth(now);
  return monthBounds(year, monthIndex - 1);
}

function hasTag(row: SyncTransaction, tag: string): boolean {
  return (row.tags ?? []).includes(tag);
}

/** Well-known money-kind tags (mirrors the phone's MoneyKindTags). */
export const OWN_TRANSFER = "own_transfer";
export const INVESTMENT = "investment";
export const SPLIT_PAYBACK = "split_payback";
export const ONE_OFF = "one_off";
/** Correction stored on the row: "Not a one-off" overrides the automatic flag. */
export const NOT_ONE_OFF = "not_one_off";
/** Correction stored on one of a merchant's spends: the insight strip stops calling that merchant recurring. */
export const NOT_RECURRING = "not_recurring";
export const USER_KINDS: readonly string[] = [OWN_TRANSFER, INVESTMENT, SPLIT_PAYBACK, ONE_OFF];

export type DebitBucket = "spend" | "own_transfer" | "bill_payment" | "investment";
export type SpendKind = "gross" | "refund" | "cashback" | "split_payback" | "none";

/** Precedence: own transfer, then card bill, then investment. */
export function debitBucket(row: SyncTransaction): DebitBucket {
  if (hasTag(row, OWN_TRANSFER)) {
    return "own_transfer";
  }
  if (hasTag(row, "repayment") || hasTag(row, "bill_payment")) {
    return "bill_payment";
  }
  return hasTag(row, INVESTMENT) ? "investment" : "spend";
}

/** The one row filter for spend (phone: SpendFilter.kindOf). [hideInvestments] drops investment-tagged debits. */
export function spendKindOf(row: SyncTransaction, hideInvestments: boolean = false): SpendKind {
  if (row.deletedAtEpochMs !== null || row.isPossibleDuplicate === true) {
    return "none";
  }
  if (row.type === "DEBIT") {
    const bucket: DebitBucket = debitBucket(row);
    return bucket === "spend" || (bucket === "investment" && !hideInvestments) ? "gross" : "none";
  }
  if (row.type === "CREDIT") {
    if (hasTag(row, "refund")) {
      return "refund";
    }
    if (hasTag(row, "cashback")) {
      return "cashback";
    }
    return hasTag(row, SPLIT_PAYBACK) ? "split_payback" : "none";
  }
  return "none";
}

/** DEBIT spend minus refund/cashback/split-payback credits; bill payments and own transfers are not spend. */
export function spendContributionMinor(row: SyncTransaction, hideInvestments: boolean = false): number {
  const kind: SpendKind = spendKindOf(row, hideInvestments);
  return kind === "gross" ? row.amountMinor : kind === "none" ? 0 : -row.amountMinor;
}

function isInRange(row: SyncTransaction, startMs: number, endMs: number): boolean {
  return row.occurredAtEpochMs >= startMs && row.occurredAtEpochMs < endMs;
}

export function monthlyBurn(
  rows: readonly SyncTransaction[],
  startMs: number,
  endMs: number,
  hideInvestments: boolean = false
): number {
  let total: number = 0;
  for (const row of rows) {
    if (!isInRange(row, startMs, endMs)) {
      continue;
    }
    total += spendContributionMinor(row, hideInvestments);
  }
  return Math.max(0, total);
}

export function sumSpendByCategory(
  rows: readonly SyncTransaction[],
  startMs: number,
  endMs: number,
  hideInvestments: boolean = false
): CategorySpend[] {
  const totals = new Map<string, number>();
  for (const row of rows) {
    if (!isInRange(row, startMs, endMs)) {
      continue;
    }
    const delta: number = spendContributionMinor(row, hideInvestments);
    if (delta === 0) {
      continue;
    }
    const key: string = row.categoryId ?? "uncategorized";
    totals.set(key, (totals.get(key) ?? 0) + delta);
  }
  return [...totals.entries()]
    .map(([categoryId, amountMinor]) => ({ categoryId, amountMinor }))
    .sort((a, b) => b.amountMinor - a.amountMinor);
}

export function categoryTakeaway(spends: readonly CategorySpend[]): string {
  const buckets: CategorySpend[] = positiveCategorySpends(spends);
  if (buckets.length === 0) {
    return "No debit spend in this period.";
  }
  const top: CategorySpend = buckets[0];
  const total: number = buckets.reduce((sum, item) => sum + item.amountMinor, 0);
  const pct: number = total === 0 ? 0 : Math.round((top.amountMinor / total) * 100);
  return `${formatInrMajor(top.amountMinor)} on ${labelCategory(top.categoryId)} (${pct}% of spend)`;
}

/** Spend buckets only; refund/cashback offsets net into the period, not a negative slice. */
export function positiveCategorySpends(spends: readonly CategorySpend[]): CategorySpend[] {
  return spends.filter((item) => item.amountMinor > 0);
}

export type ExcludedDuplicates = {
  count: number;
  amountMinor: number;
};

export function excludedDuplicates(
  rows: readonly SyncTransaction[],
  startMs: number,
  endMs: number
): ExcludedDuplicates {
  let count: number = 0;
  let amountMinor: number = 0;
  for (const row of rows) {
    if (
      row.isPossibleDuplicate !== true ||
      row.deletedAtEpochMs !== null ||
      !isInRange(row, startMs, endMs)
    ) {
      continue;
    }
    count += 1;
    amountMinor += row.amountMinor;
  }
  return { count, amountMinor };
}

export function percentChange(current: number, previous: number): number | null {
  if (previous === 0) {
    return current === 0 ? 0 : null;
  }
  return Math.round(((current - previous) / previous) * 100);
}

export type CategoryBurn = {
  categoryId: string;
  spentMinor: number;
  budgetMinor: number | null;
  remainingMinor: number | null;
  status: "unbudgeted" | "on_track" | "at_risk" | "over";
};

export type MonthSpend = {
  year: number;
  monthIndex: number;
  label: string;
  amountMinor: number;
};

export function daysInMonth(year: number, monthIndex: number): number {
  return new Date(Date.UTC(year, monthIndex + 1, 0)).getUTCDate();
}

export function projectedMonthSpend(
  spentMinor: number,
  now: Date,
  year: number,
  monthIndex: number
): number {
  const ist = new Date(now.getTime() + IST_OFFSET_MS);
  if (ist.getUTCFullYear() !== year || ist.getUTCMonth() !== monthIndex) {
    return spentMinor;
  }
  const day: number = Math.max(1, ist.getUTCDate());
  const totalDays: number = daysInMonth(year, monthIndex);
  return Math.round((spentMinor * totalDays) / day);
}

export function categoryBurns(
  spends: readonly CategorySpend[],
  budgets: readonly { categoryId: string; amountMinor: number }[],
  now: Date,
  year: number,
  monthIndex: number
): CategoryBurn[] {
  const budgetMap = new Map(
    budgets.map((row) => [row.categoryId, row.amountMinor] as const)
  );
  const spentMap = new Map(spends.map((row) => [row.categoryId, row.amountMinor] as const));
  const keys = new Set<string>([...spentMap.keys(), ...budgetMap.keys()]);
  const rows: CategoryBurn[] = [];
  for (const categoryId of keys) {
    const spentMinor: number = spentMap.get(categoryId) ?? 0;
    const budgetMinor: number | null = budgetMap.get(categoryId) ?? null;
    if (budgetMinor === null) {
      rows.push({
        categoryId,
        spentMinor,
        budgetMinor: null,
        remainingMinor: null,
        status: "unbudgeted",
      });
      continue;
    }
    const remainingMinor: number = budgetMinor - spentMinor;
    const projected: number = projectedMonthSpend(spentMinor, now, year, monthIndex);
    let status: CategoryBurn["status"] = "on_track";
    if (spentMinor > budgetMinor) {
      status = "over";
    } else if (projected > budgetMinor) {
      status = "at_risk";
    }
    rows.push({ categoryId, spentMinor, budgetMinor, remainingMinor, status });
  }
  return rows.sort((a, b) => {
    const rank = (s: CategoryBurn["status"]): number =>
      s === "over" ? 0 : s === "at_risk" ? 1 : s === "on_track" ? 2 : 3;
    const diff: number = rank(a.status) - rank(b.status);
    if (diff !== 0) {
      return diff;
    }
    return b.spentMinor - a.spentMinor;
  });
}

export function budgetExceptions(burns: readonly CategoryBurn[]): CategoryBurn[] {
  return burns.filter(
    (row: CategoryBurn): boolean => row.status === "over" || row.status === "at_risk"
  );
}

export function monthlySpendSeries(
  rows: readonly SyncTransaction[],
  now: Date = new Date(),
  monthCount: number = 6
): MonthSpend[] {
  const series: MonthSpend[] = [];
  const current = istYearMonth(now);
  for (let offset: number = monthCount - 1; offset >= 0; offset -= 1) {
    const cursor = new Date(Date.UTC(current.year, current.monthIndex - offset, 1));
    const year: number = cursor.getUTCFullYear();
    const monthIndex: number = cursor.getUTCMonth();
    const { startMs, endMs } = monthBounds(year, monthIndex);
    series.push({
      year,
      monthIndex,
      label: cursor.toLocaleString("en-IN", { month: "short", year: "2-digit", timeZone: "UTC" }),
      amountMinor: monthlyBurn(rows, startMs, endMs),
    });
  }
  return series;
}
