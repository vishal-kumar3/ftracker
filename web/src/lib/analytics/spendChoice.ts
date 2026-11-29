import {
  addDays,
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
export type PeriodChoice =
  | { kind: "this_month" }
  | { kind: "last_month" }
  | { kind: "last_30" }
  | { kind: "custom"; start: string; end: string };

export type ComparisonChoice =
  | { kind: "previous" }
  | { kind: "last_year" }
  | { kind: "average_3" }
  | { kind: "custom"; start: string; end: string };

export type SpendChoice = {
  period: PeriodChoice;
  comparison: ComparisonChoice;
  sameDayToDate: boolean;
};

export const DEFAULT_SPEND_CHOICE: SpendChoice = {
  period: { kind: "this_month" },
  comparison: { kind: "previous" },
  sameDayToDate: true,
};

const ROLLING_DAYS: number = 30;
const AVERAGE_COUNT: number = 3;

/** Inclusive UI dates map to a half-open range (end + 1 day), like the phone. */
export function resolveSpendChoice(
  choice: SpendChoice,
  nowMs: number
): { period: SpendPeriod; basis: ComparisonBasis } {
  const p: PeriodChoice = choice.period;
  const period: SpendPeriod =
    p.kind === "this_month"
      ? currentMonth(nowMs)
      : p.kind === "last_month"
        ? previousEquivalent(currentMonth(nowMs))
        : p.kind === "last_30"
          ? rollingEndingToday(ROLLING_DAYS, nowMs)
          : customRange(p.start, addDays(p.end, 1));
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
      period?: { kind?: string; start?: unknown; end?: unknown };
      comparison?: { kind?: string; start?: unknown; end?: unknown };
      sameDayToDate?: unknown;
    };
    const pr = parsed.period;
    const cr = parsed.comparison;
    let period: PeriodChoice = { kind: "this_month" };
    if (pr?.kind === "last_month" || pr?.kind === "last_30") {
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
    return { period, comparison, sameDayToDate: parsed.sameDayToDate !== false };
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

function baseLabel(period: SpendPeriod, todayYear: number): string {
  if (period.kind === "month") {
    const [y, m] = period.startDate.split("-").map(Number);
    return y === todayYear ? MONTHS[m - 1] : `${MONTHS[m - 1]} ${y}`;
  }
  return `${dayLabel(period.startDate, todayYear)}–${dayLabel(addDays(period.endDateExclusive, -1), todayYear)}`;
}

/** Same wording as the phone's SpendLabels. */
export function periodLabel(period: SpendPeriod, nowMs: number): string {
  const today: string = istDateIso(nowMs);
  if (period.kind === "rolling" && period.endDateExclusive === addDays(today, 1)) {
    return `Last ${period.days} days`;
  }
  return baseLabel(period, Number(today.slice(0, 4)));
}

export function comparisonLabel(basis: ComparisonBasis, nowMs: number): string {
  const year: number = Number(istDateIso(nowMs).slice(0, 4));
  if (basis.kind === "single") {
    const p: SpendPeriod = basis.period;
    return p.kind === "rolling" ? `the previous ${p.days} days` : baseLabel(p, year);
  }
  const unit: string = basis.periods[0].kind === "month" ? "months" : "periods";
  return `the average of the last ${basis.periods.length} ${unit}`;
}

