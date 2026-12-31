import type { SyncAccount, SyncStatement, SyncTransaction } from "../api/types";
import { statementDayOf } from "./cardCycles";
import {
  addDays,
  currentCycle,
  currentMonth,
  customRange,
  daysBetween,
  istDateIso,
  lastNEquivalentPeriods,
  previousEquivalent,
  rollingEndingToday,
  samePeriodLastYear,
  type ComparisonBasis,
  type SpendPeriod,
} from "./spendComparison";

/** Overview's own persisted choice (never synced from the phone). Mirrors the phone's SpendChoice. */
export type ScopeChoice =
  | { kind: "combined" }
  | { kind: "account"; accountId: string }
  | { kind: "selected"; accountIds: string[] };

/** 0 ids → combined, 1 → account, 2+ → selected with sorted unique ids. */
export function ofIds(ids: readonly string[]): ScopeChoice {
  const unique: string[] = [...new Set(ids.filter((id) => id !== ""))].sort();
  if (unique.length === 0) {
    return { kind: "combined" };
  }
  if (unique.length === 1) {
    return { kind: "account", accountId: unique[0] };
  }
  return { kind: "selected", accountIds: unique };
}

/** Toggle one account id. Unchecking the last remaining id keeps that one-account set. */
export function nextIdsAfterToggle(pickedIds: readonly string[], id: string, checked: boolean): string[] {
  if (!checked) {
    if (pickedIds.length <= 1) {
      return [...pickedIds];
    }
    return pickedIds.filter((picked: string) => picked !== id);
  }
  return pickedIds.includes(id) ? [...pickedIds] : [...pickedIds, id];
}

export function scopeIds(scope: ScopeChoice): readonly string[] {
  if (scope.kind === "account") {
    return [scope.accountId];
  }
  if (scope.kind === "selected") {
    return scope.accountIds;
  }
  return [];
}

export function scopeLabel(scope: ScopeChoice, accountName: string | null): string | null {
  if (scope.kind === "selected") {
    return `${scope.accountIds.length} accounts`;
  }
  if (scope.kind === "account") {
    return accountName;
  }
  return null;
}

export type PeriodChoice =
  | { kind: "this_month" }
  | { kind: "last_month" }
  | { kind: "last_30" }
  | { kind: "this_cycle" }
  | { kind: "last_cycle" }
  | { kind: "custom"; start: string; end: string };

export type ComparisonChoice =
  | { kind: "previous" }
  | { kind: "last_year" }
  | { kind: "average_3" }
  | { kind: "custom"; start: string; end: string };

export type SpendChoice = {
  scope: ScopeChoice;
  period: PeriodChoice;
  comparison: ComparisonChoice;
  sameDayToDate: boolean;
  /** Investment-tagged debits leave spend (hero, bridge, comparison). Off by default. */
  hideInvestments: boolean;
};

export const DEFAULT_SPEND_CHOICE: SpendChoice = {
  scope: { kind: "combined" },
  period: { kind: "this_month" },
  comparison: { kind: "previous" },
  sameDayToDate: true,
  hideInvestments: false,
};

const ROLLING_DAYS: number = 30;
const AVERAGE_COUNT: number = 3;

function resolvePeriod(p: PeriodChoice, nowMs: number, cycleDay: number | null): SpendPeriod {
  switch (p.kind) {
    case "this_month":
      return currentMonth(nowMs);
    case "last_month":
      return previousEquivalent(currentMonth(nowMs));
    case "last_30":
      return rollingEndingToday(ROLLING_DAYS, nowMs);
    case "this_cycle":
      return cycleDay !== null ? currentCycle(cycleDay, nowMs) : currentMonth(nowMs);
    case "last_cycle":
      return cycleDay !== null ? previousEquivalent(currentCycle(cycleDay, nowMs)) : currentMonth(nowMs);
    case "custom":
      return customRange(p.start, addDays(p.end, 1));
  }
}

/**
 * Inclusive UI dates map to a half-open range (end + 1 day), like the phone. [statementDay] is the scoped
 * card's resolved day; a cycle without one resolves as this month.
 */
export function resolveSpendChoice(
  choice: SpendChoice,
  nowMs: number,
  statementDay: number | null = null,
  /** A month opened by route replaces the stored period; the comparison follows it. */
  periodOverride?: SpendPeriod
): { period: SpendPeriod; basis: ComparisonBasis } {
  const cycleDay: number | null = choice.scope.kind === "account" ? statementDay : null;
  const period: SpendPeriod = periodOverride ?? resolvePeriod(choice.period, nowMs, cycleDay);
  const c: ComparisonChoice = choice.comparison;
  const basis: ComparisonBasis =
    c.kind === "previous"
      ? { kind: "single", period: previousEquivalent(period) }
      : c.kind === "last_year"
        ? { kind: "single", period: samePeriodLastYear(period) }
        : c.kind === "average_3"
          ? { kind: "average", periods: lastNEquivalentPeriods(period, AVERAGE_COUNT) }
          : { kind: "single", period: customRange(c.start, addDays(c.end, 1)) };
  return { period, basis };
}

function isCycle(p: PeriodChoice): boolean {
  return p.kind === "this_cycle" || p.kind === "last_cycle";
}

/** Mirrors SpendChoice.sanitize: gone account → combined + this month; unresolvable cycle → this month. */
export function sanitizeSpendChoice(
  choice: SpendChoice,
  accountExists: boolean,
  statementDay: number | null
): SpendChoice {
  if (choice.scope.kind === "account" && !accountExists) {
    return { ...choice, scope: { kind: "combined" }, period: { kind: "this_month" } };
  }
  if (isCycle(choice.period) && (choice.scope.kind !== "account" || statementDay === null)) {
    return { ...choice, period: { kind: "this_month" } };
  }
  return choice;
}

/** Mirrors SpendChoice.effective: only a live, approved, unarchived account can be scoped. */
export function effectiveSpendChoice(
  choice: SpendChoice,
  accounts: readonly SyncAccount[],
  statements: readonly SyncStatement[]
): { choice: SpendChoice; account: SyncAccount | null; statementDay: number | null } {
  const scope: ScopeChoice = choice.scope;
  if (scope.kind === "selected") {
    const liveIds: string[] = scope.accountIds.filter((id) =>
      accounts.some((a) => a.id === id && a.deletedAtEpochMs === null && a.isApproved && !a.isArchived)
    );
    const collapsed: ScopeChoice = ofIds(liveIds);
    if (collapsed.kind === "combined") {
      return {
        choice: { ...choice, scope: collapsed, period: { kind: "this_month" } },
        account: null,
        statementDay: null,
      };
    }
    if (collapsed.kind === "account") {
      return effectiveSpendChoice({ ...choice, scope: collapsed }, accounts, statements);
    }
    return {
      choice: sanitizeSpendChoice({ ...choice, scope: collapsed }, true, null),
      account: null,
      statementDay: null,
    };
  }
  const account: SyncAccount | null =
    scope.kind === "account"
      ? (accounts.find(
          (a) => a.id === scope.accountId && a.deletedAtEpochMs === null && a.isApproved && !a.isArchived
        ) ?? null)
      : null;
  const statementDay: number | null = account === null ? null : statementDayOf(account, statements);
  return { choice: sanitizeSpendChoice(choice, account !== null, statementDay), account, statementDay };
}

/** Mirrors SpendChoice.withScope: a card with a known day defaults to this cycle, anything else to this month. */
export function withScope(
  choice: SpendChoice,
  scope: ScopeChoice,
  statementDay: number | null
): SpendChoice {
  return {
    ...choice,
    scope,
    period:
      scope.kind === "account" && statementDay !== null ? { kind: "this_cycle" } : { kind: "this_month" },
  };
}

/** SpendScope.includes on the web: compareSpend itself stays scope-free. */
export function scopeRows(
  rows: readonly SyncTransaction[],
  scope: ScopeChoice
): readonly SyncTransaction[] {
  if (scope.kind === "combined") {
    return rows;
  }
  if (scope.kind === "account") {
    return rows.filter((r) => r.accountId === scope.accountId);
  }
  return rows.filter((r) => r.accountId !== null && scope.accountIds.includes(r.accountId));
}

export function isPeriodOpen(period: SpendPeriod, nowMs: number): boolean {
  return istDateIso(nowMs) < period.endDateExclusive;
}

const ISO_DAY: RegExp = /^\d{4}-\d{2}-\d{2}$/;

/** Rejects roll-over dates such as 2026-02-31 (Kotlin LocalDate.parse rejects them too). */
function isRealDay(iso: string): boolean {
  return ISO_DAY.test(iso) && !Number.isNaN(Date.parse(iso)) && addDays(iso, 0) === iso;
}

function validRange(start: unknown, end: unknown): { start: string; end: string } | null {
  if (typeof start !== "string" || typeof end !== "string") {
    return null;
  }
  if (!isRealDay(start) || !isRealDay(end)) {
    return null;
  }
  return daysBetween(start, end) < 0 ? null : { start, end };
}

/** Missing, unknown, or invalid stored values fall back to the defaults. */
export function parseStoredSpendChoice(raw: string | null): SpendChoice {
  if (raw === null) {
    return structuredClone(DEFAULT_SPEND_CHOICE);
  }
  try {
    const parsed = JSON.parse(raw) as {
      scope?: { kind?: string; accountId?: unknown; accountIds?: unknown };
      period?: { kind?: string; start?: unknown; end?: unknown };
      comparison?: { kind?: string; start?: unknown; end?: unknown };
      sameDayToDate?: unknown;
      hideInvestments?: unknown;
    };
    const sr = parsed.scope;
    const pr = parsed.period;
    const cr = parsed.comparison;
    const selectedIds: string[] =
      sr?.kind === "selected" && Array.isArray(sr.accountIds)
        ? sr.accountIds.filter((id): id is string => typeof id === "string" && id !== "")
        : [];
    const fromSelected: ScopeChoice = ofIds(selectedIds);
    const scope: ScopeChoice =
      fromSelected.kind !== "combined"
        ? fromSelected
        : sr?.kind === "account" && typeof sr.accountId === "string" && sr.accountId !== ""
          ? { kind: "account", accountId: sr.accountId }
          : { kind: "combined" };
    let period: PeriodChoice = { kind: "this_month" };
    if (
      pr?.kind === "last_month" ||
      pr?.kind === "last_30" ||
      pr?.kind === "this_cycle" ||
      pr?.kind === "last_cycle"
    ) {
      period = { kind: pr.kind };
    } else if (pr?.kind === "custom") {
      const r = validRange(pr.start, pr.end);
      if (r !== null) {
        period = { kind: "custom", ...r };
      }
    }
    let comparison: ComparisonChoice = { kind: "previous" };
    if (cr?.kind === "last_year" || cr?.kind === "average_3") {
      comparison = { kind: cr.kind };
    } else if (cr?.kind === "custom") {
      const r = validRange(cr.start, cr.end);
      if (r !== null) {
        comparison = { kind: "custom", ...r };
      }
    }
    return { scope, period, comparison, sameDayToDate: parsed.sameDayToDate !== false,
      hideInvestments: parsed.hideInvestments === true,
    };
  } catch {
    return structuredClone(DEFAULT_SPEND_CHOICE);
  }
}

const MONTHS: readonly string[] = [
  "January", "February", "March", "April", "May", "June",
  "July", "August", "September", "October", "November", "December",
];

function dayLabel(iso: string, todayYear: number): string {
  const [y, m, d] = iso.split("-").map(Number);
  const short: string = MONTHS[m - 1].slice(0, 3);
  return y === todayYear ? `${d} ${short}` : `${d} ${short} ${y}`;
}

function rangeLabel(period: SpendPeriod, todayYear: number): string {
  return `${dayLabel(period.startDate, todayYear)}–${dayLabel(addDays(period.endDateExclusive, -1), todayYear)}`;
}

function baseLabel(period: SpendPeriod, todayYear: number): string {
  if (period.kind === "month") {
    const [y, m] = period.startDate.split("-").map(Number);
    return y === todayYear ? MONTHS[m - 1] : `${MONTHS[m - 1]} ${y}`;
  }
  if (period.kind === "cycle") {
    return `cycle ${rangeLabel(period, todayYear)}`;
  }
  return rangeLabel(period, todayYear);
}

/** Same wording as the phone's SpendLabels; accountName is set for a one-account scope. */
export function periodLabel(
  period: SpendPeriod,
  nowMs: number,
  accountName: string | null = null
): string {
  const today: string = istDateIso(nowMs);
  const year: number = Number(today.slice(0, 4));
  if (period.kind === "cycle") {
    const range: string = rangeLabel(period, year);
    return accountName === null ? `cycle ${range}` : `${accountName} cycle ${range}`;
  }
  const label: string =
    period.kind === "rolling" && period.endDateExclusive === addDays(today, 1)
      ? `Last ${period.days} days`
      : baseLabel(period, year);
  return accountName === null ? label : `${accountName} · ${label}`;
}

export function comparisonLabel(basis: ComparisonBasis, nowMs: number): string {
  const year: number = Number(istDateIso(nowMs).slice(0, 4));
  if (basis.kind === "single") {
    const p: SpendPeriod = basis.period;
    return p.kind === "rolling" ? `the previous ${p.days} days` : baseLabel(p, year);
  }
  const first: SpendPeriod["kind"] = basis.periods[0].kind;
  const unit: string = first === "month" ? "months" : first === "cycle" ? "cycles" : "periods";
  return `the average of the last ${basis.periods.length} ${unit}`;
}
