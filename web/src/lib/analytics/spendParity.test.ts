import { describe, expect, it } from "vitest";
import fixture from "./spendParity.fixture.json";
import type { SyncTransaction } from "../api/types";
import {
  categoryBurns,
  categoryTakeaway,
  excludedDuplicates,
  monthlyBurn,
  monthlySpendSeries,
  sumSpendByCategory,
} from "./aggregates";
import { estimateRewardsMinor } from "./cardMetrics";
import { sumPeriodTotals, topMerchantsByDebit } from "./dashboardFilters";

const rows: SyncTransaction[] = fixture.rows as SyncTransaction[];
const startMs: number = new Date(2026, 6, 1).getTime();
const endMs: number = new Date(2026, 7, 1).getTime();

describe("phone/web spend parity", () => {
  it("matches phone spend and excludes the same duplicate", () => {
    expect(monthlyBurn(rows, startMs, endMs)).toBe(fixture.expected.monthSpendMinor);
    expect(
      excludedDuplicates(rows, startMs, endMs)
    ).toEqual({
      count: fixture.expected.excludedDuplicateCount,
      amountMinor: fixture.expected.excludedDuplicateMinor,
    });
    expect(
      fixture.budgetMinor - monthlyBurn(rows, startMs, endMs)
    ).toBe(fixture.expected.remainingMinor);
    // p9 is synced as approved (isPossibleDuplicate absent/false); re-flag it to prove the flip changes spend.
    const flagged: SyncTransaction[] = rows.map((row) =>
      row.id === "p9" ? { ...row, isPossibleDuplicate: true } : row
    );
    expect(rows.find((row) => row.id === "p9")?.isPossibleDuplicate).toBe(false);
    expect(
      monthlyBurn(rows, startMs, endMs) - monthlyBurn(flagged, startMs, endMs)
    ).toBe(fixture.expected.confirmedNewMinor);
    expect(excludedDuplicates(flagged, startMs, endMs).count).toBe(fixture.expected.excludedDuplicateCount + 1);
  });

  it("uses net spend for totals but positive buckets for category shares", () => {
    const spends = sumSpendByCategory(rows, startMs, endMs);
    expect(spends.reduce((sum, item) => sum + item.amountMinor, 0)).toBe(93632);
    expect(categoryTakeaway(spends)).toContain("(83% of spend)");
    const positive = spends.filter((item) => item.amountMinor > 0);
    const total = positive.reduce((sum, item) => sum + item.amountMinor, 0);
    expect(
      positive.reduce((sum, item) => sum + Math.round((item.amountMinor / total) * 100), 0)
    ).toBe(100);
  });

  it("keeps budgets, merchants, totals, and chart on the same filtered rows", () => {
    const burns = categoryBurns(
      sumSpendByCategory(rows, startMs, endMs),
      [{ categoryId: "dining", amountMinor: 50000 }, { categoryId: "groceries", amountMinor: 50000 }],
      new Date(2026, 6, 15),
      2026,
      6
    );
    expect(burns.find((row) => row.categoryId === "dining")).toMatchObject({
      remainingMinor: -55376,
      status: "over",
    });
    expect(topMerchantsByDebit(rows.filter((row) => row.occurredAtEpochMs >= startMs && row.occurredAtEpochMs < endMs), 1))
      .toEqual([{ merchantName: "SWIGGY", amountMinor: 105376, count: 1 }]);
    expect(sumPeriodTotals(rows.filter((row) => row.occurredAtEpochMs >= startMs && row.occurredAtEpochMs < endMs)).debitCount).toBe(4);
    expect(monthlySpendSeries(rows, new Date(2026, 6, 15), 6).at(-1)?.amountMinor).toBe(93632);
  });

  it("rewards estimate uses the same exclusions as spend (parity with Kotlin AccountMetricsTest)", () => {
    const account = { id: "acc-r", rewardBaseBps: 100, rewardCategoryJson: null } as never;
    const base = { ...rows[0], accountId: "acc-r", type: "DEBIT", amountMinor: 100000, occurredAtEpochMs: startMs + 1, deletedAtEpochMs: null, categoryId: null };
    const set: SyncTransaction[] = [
      { ...base, id: "k" },
      { ...base, id: "rp", tags: ["repayment"] },
      { ...base, id: "bp", tags: ["bill_payment"] },
      { ...base, id: "du", isPossibleDuplicate: true },
    ];
    expect(estimateRewardsMinor(account, set, startMs, endMs)).toBe(1000);
  });
});
