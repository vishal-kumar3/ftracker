import { describe, expect, it } from "vitest";
import type { SyncTransaction } from "../api/types";
import { monthBounds, monthlyBurn } from "./aggregates";

import { addsUp, categoryChanges, cumulativeByDay, comparisonWindows, firstOverBudgetDay } from "./monthReport";
import { istEpochMs } from "../spends/istTime";

function tx(partial: Partial<SyncTransaction> & Pick<SyncTransaction, "id">): SyncTransaction {
  return {
    sourceBankCode: "SBI",
    type: "DEBIT",
    amountMinor: 10000,
    currencyCode: "INR",
    channel: "UPI",
    instrumentType: "CARD",
    instrumentLastDigits: null,
    merchantName: "Synthetic Merchant",
    reference: null,
    availableBalanceMinor: null,
    occurredAtEpochMs: istEpochMs("2026-12-10", "12:00"),
    createdAtEpochMs: 1,
    updatedAtEpochMs: 5,
    deletedAtEpochMs: null,
    categoryId: "dining",
    accountId: "acc-1",
    transferCounterpartyAccountId: null,
    tags: [],
    ...partial,
  } as SyncTransaction;
}

const NOW: number = istEpochMs("2026-12-30", "18:42");
const DECEMBER = monthBounds(2026, 11);

describe("month adds up", () => {
  const rows: SyncTransaction[] = [
    tx({ id: "spend", amountMinor: 3_000_00 }),
    tx({ id: "one-off", amountMinor: 1_000_00, tags: ["one_off"] }),
    tx({ id: "own", amountMinor: 500_00, tags: ["own_transfer"] }),
    tx({ id: "bill", amountMinor: 800_00, tags: ["repayment"] }),
    tx({ id: "invest", amountMinor: 200_00, tags: ["investment"] }),
    tx({ id: "refund", type: "CREDIT", amountMinor: 150_00, tags: ["refund"] }),
    tx({ id: "salary", type: "CREDIT", amountMinor: 90_000_00 }),
    tx({ id: "dup", amountMinor: 999_00, isPossibleDuplicate: true }),
    tx({ id: "gone", amountMinor: 999_00, deletedAtEpochMs: 9 }),
    tx({ id: "outside", amountMinor: 999_00, occurredAtEpochMs: istEpochMs("2026-11-30", "12:00") }),
  ];

  it("splits money out into spend, savings, bills, investments, refunds and one-offs", () => {
    const report = addsUp(rows, DECEMBER.startMs, DECEMBER.endMs, true);
    expect(report.moneyOutMinor).toBe(5_500_00);
    expect(report.ownSavingsMinor).toBe(500_00);
    expect(report.cardBillsMinor).toBe(800_00);
    expect(report.investmentsMinor).toBe(200_00);
    expect(report.spentMinor).toBe(4_000_00);
    expect(report.refundsMinor).toBe(150_00);
    expect(report.netSpendMinor).toBe(3_850_00);
    expect(report.oneOffMinor).toBe(1_000_00);
    expect(report.everydayMinor).toBe(2_850_00);
  });

  it("agrees with the phone's net spend rule whether investments are hidden or counted", () => {
    expect(addsUp(rows, DECEMBER.startMs, DECEMBER.endMs).netSpendMinor).toBe(
      monthlyBurn(rows, DECEMBER.startMs, DECEMBER.endMs),
    );
    expect(addsUp(rows, DECEMBER.startMs, DECEMBER.endMs, true).netSpendMinor).toBe(
      monthlyBurn(rows, DECEMBER.startMs, DECEMBER.endMs, true),
    );
  });
});

describe("month comparison", () => {
  it("compares the same number of days when asked, and the whole month otherwise", () => {
    const sameDays = comparisonWindows("2026-12", "month_before", true, NOW, "2026-12");
    expect(sameDays.current.endMs - sameDays.current.startMs).toBe(30 * 24 * 3600 * 1000);
    expect(sameDays.previous.endMs - sameDays.previous.startMs).toBe(30 * 24 * 3600 * 1000);
    const whole = comparisonWindows("2026-12", "same_month_last_year", false, NOW, "2026-12");
    expect(whole.previous.endMs - whole.previous.startMs).toBe(31 * 24 * 3600 * 1000);
    const february = comparisonWindows("2027-03", "same_month_last_year", true, NOW, "2026-12");
    expect(february.previous.endMs - february.previous.startMs).toBe(31 * 24 * 3600 * 1000);
  });

  it("lists biggest category moves first, with uncategorised spend as null", () => {
    const changes = categoryChanges(
      [{ categoryId: "other", amountMinor: 1_188_500 }, { categoryId: "uncategorized", amountMinor: 24_000 }],
      [{ categoryId: "other", amountMinor: 0 }, { categoryId: "shopping", amountMinor: 1_634_000 }],
    );
    expect(changes.map((c) => c.categoryId)).toEqual(["shopping", "other", null]);
    expect(changes[0].changeMinor).toBe(-1_634_000);
  });

  it("finds the first day the running total passes the budget", () => {
    const start: number = DECEMBER.startMs;
    const cumulative = cumulativeByDay([tx({ id: "a", amountMinor: 30_000, occurredAtEpochMs: start + 86_400_000 * 2 })], start, 5);
    expect(cumulative).toEqual([0, 0, 30_000, 30_000, 30_000]);
    expect(firstOverBudgetDay(cumulative, 20_000)).toBe(2);
    expect(firstOverBudgetDay(cumulative, 40_000)).toBeNull();
    expect(firstOverBudgetDay(cumulative, null)).toBeNull();
  });
});
