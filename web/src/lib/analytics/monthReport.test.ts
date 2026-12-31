import { describe, expect, it } from "vitest";
import type { SyncTransaction } from "../api/types";
import { istEpochMs } from "../spends/istTime";
import { causeRows, cumulativeByDay, firstOverBudgetDay } from "./monthReport";
import { resolveSpendChoice, DEFAULT_SPEND_CHOICE } from "./spendChoice";
import { calendarMonth } from "./spendComparison";

describe("month report", () => {
  it("lists biggest moves first, including a key that vanished", () => {
    const rows = causeRows(
      new Map<string | null, number>([["other", 1_188_500], [null, 24_000]]),
      new Map<string | null, number>([["shopping", 1_634_000]]),
    );
    expect(rows.map((row) => row.key)).toEqual(["shopping", "other", null]);
    expect(rows[0].changeMinor).toBe(-1_634_000);
  });

  it("compares a month opened by route with the month before it, not the saved period", () => {
    const now: number = istEpochMs("2026-12-30", "18:42");
    const resolved = resolveSpendChoice(DEFAULT_SPEND_CHOICE, now, null, calendarMonth(2026, 10));
    expect(resolved.period.startDate).toBe("2026-10-01");
    expect(resolved.basis).toEqual({ kind: "single", period: calendarMonth(2026, 9) });
  });

  it("finds the first day the running total passes the budget", () => {
    const start: number = istEpochMs("2026-12-01", "00:00");
    const row = {
      type: "DEBIT",
      amountMinor: 30_000,
      occurredAtEpochMs: start + 86_400_000 * 2,
      deletedAtEpochMs: null,
      tags: [],
    } as unknown as SyncTransaction;
    const cumulative: number[] = cumulativeByDay([row], start, 5);
    expect(cumulative).toEqual([0, 0, 30_000, 30_000, 30_000]);
    expect(firstOverBudgetDay(cumulative, 20_000)).toBe(2);
    expect(firstOverBudgetDay(cumulative, 40_000)).toBeNull();
    expect(firstOverBudgetDay(cumulative, null)).toBeNull();
  });
});
