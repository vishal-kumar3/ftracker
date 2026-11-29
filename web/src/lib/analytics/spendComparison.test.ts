import { describe, expect, it } from "vitest";
import fixture from "./spendComparison.fixture.json";
import type { SyncTransaction } from "../api/types";
import {
  comparisonLabel,
  DEFAULT_SPEND_CHOICE,
  parseStoredSpendChoice,
  periodLabel,
  resolveSpendChoice,
  type SpendChoice,
} from "./spendChoice";
import {
  calendarMonth,
  compareSpend,
  comparisonHeadlineLabel,
  customRange,
  previousEquivalent,
  rollingWindow,
  samePeriodLastYear,
  type SpendBreakdown,
} from "./spendComparison";

const rows: SyncTransaction[] = fixture.rows as SyncTransaction[];

const strip = (b: SpendBreakdown) => ({
  gross: b.grossMinor,
  refund: b.refundMinor,
  cashback: b.cashbackMinor,
  net: b.netMinor,
});

// The Kotlin SpendComparisonParityTest reads this same fixture, so phone and web agree by construction.
describe("phone/web comparison parity (shared fixture, runs under any TZ)", () => {
  for (const scenario of fixture.scenarios) {
    it(scenario.name, () => {
      const choice = scenario.choice as SpendChoice;
      const { period, basis } = resolveSpendChoice(choice, scenario.nowEpochMs);
      const r = compareSpend(rows, period, basis, scenario.nowEpochMs, choice.sameDayToDate);
      const e = scenario.expected;
      expect(strip(r.current)).toEqual(e.current);
      expect(strip(r.comparison)).toEqual(e.comparison);
      expect(r.deltaMinor).toBe(e.deltaMinor);
      expect(r.currentDays).toBe(e.currentDays);
      expect(r.comparisonDays).toBe(e.comparisonDays);
      expect(r.currentPerDayMinor).toBe(e.currentPerDayMinor);
      expect(r.comparisonPerDayMinor).toBe(e.comparisonPerDayMinor);
      expect(r.isClamped).toBe(e.isClamped);
      expect(r.showPerDay).toBe(e.showPerDay);
      expect(r.topCategoryCauses.map((c) => ({ key: c.key, deltaMinor: c.deltaMinor }))).toEqual(
        e.topCategory
      );
      expect(r.topMerchantCauses.map((c) => ({ key: c.key, deltaMinor: c.deltaMinor }))).toEqual(
        e.topMerchant
      );
    });
  }

  it("March 31 against February clamps and says so (hand-checked figures)", () => {
    const s = fixture.scenarios.find((x) => x.name.startsWith("open March 31"))!;
    expect(s.expected).toMatchObject({
      deltaMinor: 41000,
      currentDays: 31,
      comparisonDays: 28,
      isClamped: true,
      showPerDay: true,
    });
  });

  it("edge scenarios keep their hand-checked shape", () => {
    const by = (n: string) => fixture.scenarios.find((x) => x.name === n)!.expected;
    expect(by("net floored at zero").current).toMatchObject({ gross: 10000, refund: 50000, net: 0 });
    expect(by("repayment-tagged debit excluded").current.gross).toBe(0);
    expect(by("custom period starting in the future")).toMatchObject({ currentDays: 0, currentPerDayMinor: 0 });
    expect(by("exact zero delta")).toMatchObject({ deltaMinor: 0, topCategory: [], topMerchant: [] });
    expect(by("empty comparison period").comparison.net).toBe(0);
  });

  it("puts 23:30 IST on the old month and 00:30 IST on the new one", () => {
    const now = Date.parse("2026-12-05T12:00:00+05:30");
    const nov = compareSpend(rows, calendarMonth(2026, 11), { kind: "single", period: calendarMonth(2026, 10) }, now);
    expect(nov.current.byMerchant.get("early bird cafe")).toBe(44400);
    expect(nov.current.byMerchant.has("late night cafe")).toBe(false);
    expect(nov.comparison.byMerchant.get("late night cafe")).toBe(77700);
  });
});

describe("period model", () => {
  it("mirrors the phone's previous / last-year rules", () => {
    expect(previousEquivalent(calendarMonth(2027, 1))).toEqual(calendarMonth(2026, 12));
    expect(samePeriodLastYear(calendarMonth(2026, 2))).toEqual(calendarMonth(2025, 2));
    expect(previousEquivalent(customRange("2026-10-01", "2026-10-21"))).toEqual(
      customRange("2026-09-11", "2026-10-01")
    );
    expect(previousEquivalent(rollingWindow(30, "2026-11-16"))).toEqual(
      rollingWindow(30, "2026-10-17")
    );
    // Leap day clamps like java.time minusYears.
    expect(samePeriodLastYear(customRange("2028-02-29", "2028-03-05"))).toEqual(
      customRange("2027-02-28", "2027-03-05")
    );
    expect(() => customRange("2026-10-01", "2026-10-01")).toThrow();
  });

  it("maps inclusive UI dates to a half-open range", () => {
    const { period } = resolveSpendChoice(
      { ...DEFAULT_SPEND_CHOICE, period: { kind: "custom", start: "2026-10-01", end: "2026-10-20" } },
      Date.parse("2026-11-15T12:00:00+05:30")
    );
    expect(period).toEqual(customRange("2026-10-01", "2026-10-21"));
  });

  it("labels like the phone", () => {
    const now = Date.parse("2026-11-15T12:00:00+05:30");
    const { period, basis } = resolveSpendChoice(
      { ...DEFAULT_SPEND_CHOICE, comparison: { kind: "last_year" } },
      now
    );
    expect(periodLabel(period, now)).toBe("November");
    expect(comparisonLabel(basis, now)).toBe("November 2025");
    expect(periodLabel(rollingWindow(30, "2026-11-16"), now)).toBe("Last 30 days");
    expect(
      comparisonLabel(resolveSpendChoice({ ...DEFAULT_SPEND_CHOICE, comparison: { kind: "average_3" } }, now).basis, now)
    ).toBe("the average of the last 3 months");
  });
});

describe("stored choice", () => {
  it("defaults when missing, unknown, or invalid", () => {
    expect(parseStoredSpendChoice(null)).toEqual(DEFAULT_SPEND_CHOICE);
    expect(parseStoredSpendChoice("{nope")).toEqual(DEFAULT_SPEND_CHOICE);
    expect(
      parseStoredSpendChoice(
        JSON.stringify({ period: { kind: "custom", start: "2026-10-09", end: "2026-10-01" }, comparison: { kind: "x" } })
      )
    ).toEqual(DEFAULT_SPEND_CHOICE);
  });

  it("rejects impossible calendar dates instead of rolling them over", () => {
    for (const [start, end] of [["2026-02-31", "2026-03-05"], ["2026-03-01", "2026-04-31"]]) {
      expect(
        parseStoredSpendChoice(JSON.stringify({ period: { kind: "custom", start, end }, comparison: { kind: "previous" } }))
      ).toEqual(DEFAULT_SPEND_CHOICE);
    }
  });

  it("round-trips a saved choice", () => {
    const saved: SpendChoice = {
      period: { kind: "custom", start: "2026-10-01", end: "2026-10-20" },
      comparison: { kind: "average_3" },
      sameDayToDate: false,
    };
    expect(parseStoredSpendChoice(JSON.stringify(saved))).toEqual(saved);
  });
});

describe("comparisonHeadlineLabel", () => {
  const single = (p: ReturnType<typeof calendarMonth>) => ({ kind: "single" as const, period: p });
  it("names the same days only when the comparison was partial", () => {
    expect(comparisonHeadlineLabel(single(calendarMonth(2026, 10)), 15, "October")).toBe(
      "the same days of October"
    );
    // 31 Mar vs February clamp: all 28 February days counted.
    expect(comparisonHeadlineLabel(single(calendarMonth(2026, 2)), 28, "February")).toBe("February");
    expect(comparisonHeadlineLabel(single(calendarMonth(2026, 10)), 31, "October")).toBe("October");
  });
});
