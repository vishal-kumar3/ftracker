import { describe, expect, it } from "vitest";
import {
  categoryTakeaway,
  monthlyBurn,
  monthBounds,
  percentChange,
  sumSpendByCategory,
} from "./lib/analytics/aggregates";
import type { SyncTransaction } from "./lib/api/types";
import { matchRule, type MerchantRule } from "./lib/rules/merchantRules";

function tx(partial: Partial<SyncTransaction> & Pick<SyncTransaction, "id">): SyncTransaction {
  return {
    sourceBankCode: "HDFC",
    type: "DEBIT",
    amountMinor: 10000,
    currencyCode: "INR",
    channel: "UPI",
    instrumentType: "BANK_ACCOUNT",
    instrumentLastDigits: "1234",
    merchantName: "TEST",
    reference: null,
    availableBalanceMinor: null,
    occurredAtEpochMs: Date.UTC(2026, 6, 10),
    createdAtEpochMs: 1,
    updatedAtEpochMs: 1,
    deletedAtEpochMs: null,
    categoryId: "dining",
    ...partial,
  };
}

describe("aggregates", () => {
  it("sums debit spend by category for a month", () => {
    const { startMs, endMs } = monthBounds(2026, 6);
    const rows = [
      tx({ id: "1", amountMinor: 45000, categoryId: "groceries", occurredAtEpochMs: Date.UTC(2026, 6, 5) }),
      tx({ id: "2", amountMinor: 20000, categoryId: "dining", occurredAtEpochMs: Date.UTC(2026, 6, 8) }),
      tx({ id: "3", amountMinor: 99999, categoryId: "dining", type: "CREDIT", occurredAtEpochMs: Date.UTC(2026, 6, 8) }),
      tx({
        id: "4",
        amountMinor: 10000,
        categoryId: "dining",
        deletedAtEpochMs: 2,
        occurredAtEpochMs: Date.UTC(2026, 6, 8),
      }),
      tx({ id: "5", amountMinor: 5000, categoryId: null, occurredAtEpochMs: Date.UTC(2026, 5, 8) }),
    ];
    expect(monthlyBurn(rows, startMs, endMs)).toBe(65000);
    expect(sumSpendByCategory(rows, startMs, endMs)).toEqual([
      { categoryId: "groceries", amountMinor: 45000 },
      { categoryId: "dining", amountMinor: 20000 },
    ]);
    expect(categoryTakeaway(sumSpendByCategory(rows, startMs, endMs))).toContain("Groceries");
  });

  it("computes percent change", () => {
    expect(percentChange(110, 100)).toBe(10);
    expect(percentChange(0, 0)).toBe(0);
    expect(percentChange(50, 0)).toBeNull();
  });
});

describe("merchantRules", () => {
  it("matches merchant contains case-insensitively", () => {
    const rules: MerchantRule[] = [
      { id: "1", merchantContains: "dominos", categoryId: "dining" },
    ];
    expect(matchRule("Pizza Hut", rules)).toBeNull();
    expect(matchRule("DominoS India", rules)?.categoryId).toBe("dining");
    expect(matchRule(null, rules)).toBeNull();
  });
});
