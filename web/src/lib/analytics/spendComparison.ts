import type { SyncTransaction } from "../api/types";
import { istDayStartMs } from "./aggregates";

/**
 * Mirrors the phone engine (SpendPeriod, SpendBreakdown, SpendComparison.compare) so the same rows,
 * period, and comparison give the same numbers. Parity is enforced by spendComparison.test.ts
 * against a fixture the Kotlin unit test also reads. Scope is applied by the caller (`scopeRows`), so
 * compareSpend stays scope-free.
 */

const IST_OFFSET_MS: number = 330 * 60 * 1000;
const DAY_MS: number = 86_400_000;
const TOP: number = 3;
const UNKNOWN_MERCHANT: string = "unknown";

/** IST day-aligned period: [startDate, endDateExclusive), ISO `YYYY-MM-DD`. */
export type SpendPeriod =
  | { kind: "month"; startDate: string; endDateExclusive: string }
  | { kind: "custom"; startDate: string; endDateExclusive: string }
  | { kind: "rolling"; startDate: string; endDateExclusive: string; days: number }
  | {
      kind: "cycle";
      startDate: string;
      endDateExclusive: string;
      statementDay: number;
      closeYear: number;
      closeMonth: number;
    };

export type ComparisonBasis =
  | { kind: "single"; period: SpendPeriod }
  | { kind: "average"; periods: SpendPeriod[] };

export type SpendBreakdown = {
  grossMinor: number;
  refundMinor: number;
  cashbackMinor: number;
  netMinor: number;
  byCategory: Map<string | null, number>;
  byMerchant: Map<string, number>;
};

export type CauseDelta<K> = {
  key: K;
  currentMinor: number;
  comparisonMinor: number;
  deltaMinor: number;
};

export type SpendComparisonResult = {
  current: SpendBreakdown;
  comparison: SpendBreakdown;
  deltaMinor: number;
  currentDays: number;
  comparisonDays: number;
  currentPerDayMinor: number;
  comparisonPerDayMinor: number;
  isClamped: boolean;
  showPerDay: boolean;
  topCategoryCauses: CauseDelta<string | null>[];
  topMerchantCauses: CauseDelta<string>[];
};

// --- ISO date helpers (whole-day UTC math; no local-zone dependence) ---

function dayNumber(iso: string): number {
  return Math.round(Date.parse(`${iso}T00:00:00Z`) / DAY_MS);
}

function isoFromDayNumber(day: number): string {
  return new Date(day * DAY_MS).toISOString().slice(0, 10);
}

export function addDays(iso: string, days: number): string {
  return isoFromDayNumber(dayNumber(iso) + days);
}

export function daysBetween(startIso: string, endIso: string): number {
  return dayNumber(endIso) - dayNumber(startIso);
}

function ymd(iso: string): { year: number; month: number; day: number } {
  const [year, month, day] = iso.split("-").map(Number);
  return { year, month, day };
}

function lengthOfMonth(year: number, month: number): number {
  return new Date(Date.UTC(year, month, 0)).getUTCDate();
}

function pad(n: number, width: number): string {
  return String(n).padStart(width, "0");
}

function isoOf(year: number, month: number, day: number): string {
  return `${pad(year, 4)}-${pad(month, 2)}-${pad(day, 2)}`;
}

/** java.time semantics: the day-of-month clamps to the target month's length. */
export function plusMonths(iso: string, months: number): string {
  const { year, month, day } = ymd(iso);
  const index: number = year * 12 + (month - 1) + months;
  const y: number = Math.floor(index / 12);
  const m: number = (index % 12) + 1;
  return isoOf(y, m, Math.min(day, lengthOfMonth(y, m)));
}

export function minusYears(iso: string, years: number): string {
  return plusMonths(iso, -12 * years);
}

export function istDateIso(nowMs: number): string {
  return new Date(nowMs + IST_OFFSET_MS).toISOString().slice(0, 10);
}

// --- periods ---

export function calendarMonth(year: number, month: number): SpendPeriod {
  const startDate: string = isoOf(year, month, 1);
  return { kind: "month", startDate, endDateExclusive: plusMonths(startDate, 1) };
}

export function customRange(startDate: string, endDateExclusive: string): SpendPeriod {
  if (daysBetween(startDate, endDateExclusive) < 1) {
    throw new Error("CustomRange must be at least one day");
  }
  return { kind: "custom", startDate, endDateExclusive };
}

export function rollingWindow(days: number, endDateExclusive: string): SpendPeriod {
  if (days <= 0) {
    throw new Error("RollingWindow days must be positive");
  }
  return { kind: "rolling", startDate: addDays(endDateExclusive, -days), endDateExclusive, days };
}

export function currentMonth(nowMs: number): SpendPeriod {
  const { year, month } = ymd(istDateIso(nowMs));
  return calendarMonth(year, month);
}

export function rollingEndingToday(days: number, nowMs: number): SpendPeriod {
  return rollingWindow(days, addDays(istDateIso(nowMs), 1));
}

function closingDate(statementDay: number, year: number, month: number): string {
  return isoOf(year, month, Math.min(statementDay, lengthOfMonth(year, month)));
}

/** Mirrors SpendPeriod.CardCycle: closes on statementDay (clamped to month end) of closeYear-closeMonth. */
export function cardCycle(statementDay: number, closeYear: number, closeMonth: number): SpendPeriod {
  if (!Number.isInteger(statementDay) || statementDay < 1 || statementDay > 31) {
    throw new Error("statementDay must be 1-31");
  }
  const prev = ymd(plusMonths(isoOf(closeYear, closeMonth, 1), -1));
  return {
    kind: "cycle",
    startDate: addDays(closingDate(statementDay, prev.year, prev.month), 1),
    endDateExclusive: addDays(closingDate(statementDay, closeYear, closeMonth), 1),
    statementDay,
    closeYear,
    closeMonth,
  };
}

export function cycleContaining(statementDay: number, iso: string): SpendPeriod {
  const { year, month, day } = ymd(iso);
  if (day <= Math.min(statementDay, lengthOfMonth(year, month))) {
    return cardCycle(statementDay, year, month);
  }
  const next = ymd(plusMonths(isoOf(year, month, 1), 1));
  return cardCycle(statementDay, next.year, next.month);
}

export function currentCycle(statementDay: number, nowMs: number): SpendPeriod {
  return cycleContaining(statementDay, istDateIso(nowMs));
}

export function dayCount(period: SpendPeriod): number {
  return daysBetween(period.startDate, period.endDateExclusive);
}

export function previousEquivalent(period: SpendPeriod): SpendPeriod {
  switch (period.kind) {
    case "month": {
      const { year, month } = ymd(plusMonths(period.startDate, -1));
      return calendarMonth(year, month);
    }
    case "custom":
      return customRange(addDays(period.startDate, -dayCount(period)), period.startDate);
    case "rolling":
      return rollingWindow(period.days, period.startDate);
    case "cycle": {
      const { year, month } = ymd(plusMonths(isoOf(period.closeYear, period.closeMonth, 1), -1));
      return cardCycle(period.statementDay, year, month);
    }
  }
}

export function samePeriodLastYear(period: SpendPeriod): SpendPeriod {
  if (period.kind === "month") {
    const { year, month } = ymd(period.startDate);
    return calendarMonth(year - 1, month);
  }
  if (period.kind === "cycle") {
    return cardCycle(period.statementDay, period.closeYear - 1, period.closeMonth);
  }
  const start: string = minusYears(period.startDate, 1);
  const end: string = minusYears(period.endDateExclusive, 1);
  const minEnd: string = addDays(start, 1);
  return customRange(start, end > minEnd ? end : minEnd);
}

/** Equivalent periods before this one, nearest first. */
export function lastNEquivalentPeriods(period: SpendPeriod, n: number): SpendPeriod[] {
  const out: SpendPeriod[] = [];
  let p: SpendPeriod = period;
  for (let i: number = 0; i < n; i += 1) {
    p = previousEquivalent(p);
    out.push(p);
  }
  return out;
}

// --- breakdown ---

type Kind = "gross" | "refund" | "cashback" | "none";

function hasTag(row: SyncTransaction, tag: string): boolean {
  return (row.tags ?? []).includes(tag);
}

/** Same filter as spendContributionMinor, but keeping refund and cashback apart. */
function kindOf(row: SyncTransaction): Kind {
  if (row.deletedAtEpochMs !== null || row.isPossibleDuplicate === true) {
    return "none";
  }
  if (row.type === "DEBIT") {
    return hasTag(row, "repayment") || hasTag(row, "bill_payment") ? "none" : "gross";
  }
  if (row.type === "CREDIT") {
    if (hasTag(row, "refund")) {
      return "refund";
    }
    return hasTag(row, "cashback") ? "cashback" : "none";
  }
  return "none";
}

export function merchantKey(name: string | null | undefined): string {
  const key: string = (name ?? "").trim().toLowerCase();
  return key === "" ? UNKNOWN_MERCHANT : key;
}

function bump<K>(map: Map<K, number>, key: K, by: number): void {
  map.set(key, (map.get(key) ?? 0) + by);
}

export function computeBreakdown(
  rows: readonly SyncTransaction[],
  startMs: number,
  endMs: number
): SpendBreakdown {
  let gross: number = 0;
  let refund: number = 0;
  let cashback: number = 0;
  const byCategory = new Map<string | null, number>();
  const byMerchant = new Map<string, number>();
  for (const row of rows) {
    if (row.occurredAtEpochMs < startMs || row.occurredAtEpochMs >= endMs) {
      continue;
    }
    const kind: Kind = kindOf(row);
    if (kind === "none") {
      continue;
    }
    const signed: number = kind === "gross" ? row.amountMinor : -row.amountMinor;
    if (kind === "gross") {
      gross += row.amountMinor;
      // Refund/cashback live in refundMinor/cashbackMinor; never a category cause.
      bump(byCategory, row.categoryId ?? null, signed);
    } else if (kind === "refund") {
      refund += row.amountMinor;
    } else {
      cashback += row.amountMinor;
    }
    bump(byMerchant, merchantKey(row.merchantName), signed);
  }
  return {
    grossMinor: gross,
    refundMinor: refund,
    cashbackMinor: cashback,
    netMinor: Math.max(0, gross - refund - cashback),
    byCategory,
    byMerchant,
  };
}

// --- compare ---

/** Kotlin Long division truncates toward zero. */
function div(a: number, b: number): number {
  return Math.trunc(a / b);
}

function averageBreakdown(parts: readonly SpendBreakdown[], n: number): SpendBreakdown {
  const sum = (pick: (b: SpendBreakdown) => number): number =>
    parts.reduce((total, b) => total + pick(b), 0);
  function merge<K>(maps: readonly Map<K, number>[]): Map<K, number> {
    const out = new Map<K, number>();
    for (const m of maps) {
      for (const [k, v] of m) {
        bump(out, k, v);
      }
    }
    return new Map([...out].map(([k, v]) => [k, div(v, n)] as const));
  }
  return {
    grossMinor: div(sum((b) => b.grossMinor), n),
    refundMinor: div(sum((b) => b.refundMinor), n),
    cashbackMinor: div(sum((b) => b.cashbackMinor), n),
    netMinor: div(sum((b) => b.netMinor), n),
    byCategory: merge(parts.map((b) => b.byCategory)),
    byMerchant: merge(parts.map((b) => b.byMerchant)),
  };
}

function compareText(a: string, b: string): number {
  return a < b ? -1 : a > b ? 1 : 0;
}

function topDeltas<K extends string | null>(
  cur: Map<K, number>,
  cmp: Map<K, number>
): CauseDelta<K>[] {
  const keys = new Set<K>([...cur.keys(), ...cmp.keys()]);
  return [...keys]
    .map((key): CauseDelta<K> => {
      const c: number = cur.get(key) ?? 0;
      const o: number = cmp.get(key) ?? 0;
      return { key, currentMinor: c, comparisonMinor: o, deltaMinor: c - o };
    })
    .filter((d) => d.deltaMinor !== 0)
    .sort(
      (a, b) =>
        Math.abs(b.deltaMinor) - Math.abs(a.deltaMinor) ||
        compareText(a.key ?? "", b.key ?? "")
    )
    .slice(0, TOP);
}

/**
 * Headline label for the comparison. Mirrors HomeUiModels.comparisonHeadlineLabel: when only some days of a
 * calendar/custom single period were counted, say "the same days of" instead of naming the whole period.
 */
export function comparisonHeadlineLabel(
  basis: ComparisonBasis,
  comparisonDays: number,
  fullLabel: string
): string {
  return basis.kind === "single" &&
    basis.period.kind !== "rolling" &&
    comparisonDays < dayCount(basis.period)
    ? `the same days of ${fullLabel}`
    : fullLabel;
}

export function compareSpend(
  rows: readonly SyncTransaction[],
  current: SpendPeriod,
  comparison: ComparisonBasis,
  nowMs: number,
  sameDayToDate: boolean = true
): SpendComparisonResult {
  const today: string = istDateIso(nowMs);
  const isOpen: boolean = today < current.endDateExclusive;
  const total: number = dayCount(current);
  const elapsedDays: number = isOpen
    ? Math.min(Math.max(daysBetween(current.startDate, today) + 1, 0), total)
    : total;
  const startOf = (iso: string): number => istDayStartMs(...isoParts(iso));
  const curEndMs: number = startOf(addDays(current.startDate, elapsedDays));
  const cur: SpendBreakdown = computeBreakdown(rows, startOf(current.startDate), curEndMs);
  const periods: SpendPeriod[] =
    comparison.kind === "single" ? [comparison.period] : comparison.periods;
  if (periods.length === 0) {
    throw new Error("comparison needs at least one period");
  }
  let clamped: boolean = false;
  let totalDays: number = 0;
  let anyLengthDiffers: boolean = false;
  const parts: SpendBreakdown[] = [];
  for (const p of periods) {
    const pDays: number = dayCount(p);
    let days: number = pDays;
    if (isOpen && sameDayToDate) {
      if (elapsedDays > pDays) {
        clamped = true;
      }
      days = Math.min(elapsedDays, pDays);
    }
    const endMs: number = startOf(addDays(p.startDate, days));
    parts.push(computeBreakdown(rows, startOf(p.startDate), endMs));
    totalDays += days;
    if (days !== elapsedDays) {
      anyLengthDiffers = true;
    }
  }
  const n: number = periods.length;
  const cmp: SpendBreakdown = averageBreakdown(parts, n);
  return {
    current: cur,
    comparison: cmp,
    deltaMinor: cur.netMinor - cmp.netMinor,
    currentDays: elapsedDays,
    comparisonDays: div(totalDays, n),
    currentPerDayMinor: elapsedDays === 0 ? 0 : div(cur.netMinor, elapsedDays),
    comparisonPerDayMinor:
      totalDays === 0 ? 0 : div(parts.reduce((t, b) => t + b.netMinor, 0), totalDays),
    isClamped: clamped,
    showPerDay: clamped || anyLengthDiffers,
    topCategoryCauses: topDeltas(cur.byCategory, cmp.byCategory),
    topMerchantCauses: topDeltas(cur.byMerchant, cmp.byMerchant),
  };
}

function isoParts(iso: string): [number, number, number] {
  const { year, month, day } = ymd(iso);
  return [year, month - 1, day];
}
