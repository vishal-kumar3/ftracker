import { describe, expect, it } from "vitest";
import {
  budgetExceptions,
  categoryBurns,
  categoryTakeaway,
  monthlyBurn,
  monthlySpendSeries,
  monthBounds,
  percentChange,
  projectedMonthSpend,
  sumSpendByCategory,
} from "./lib/analytics/aggregates";
import type { SyncTransaction } from "./lib/api/types";
import { totalBudgetMinor, upsertBudget } from "./lib/budgets/categoryBudgets";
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
    accountId: null,
    transferCounterpartyAccountId: null,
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

  it("nets refund and cashback credits and skips bill-payment debits", () => {
    const { startMs, endMs } = monthBounds(2026, 6);
    const rows = [
      tx({ id: "d", amountMinor: 100000, categoryId: "dining", occurredAtEpochMs: Date.UTC(2026, 6, 5) }),
      tx({
        id: "r",
        amountMinor: 20000,
        type: "CREDIT",
        categoryId: "refund",
        tags: ["refund"],
        occurredAtEpochMs: Date.UTC(2026, 6, 6),
      }),
      tx({
        id: "c",
        amountMinor: 5000,
        type: "CREDIT",
        categoryId: "cashback",
        tags: ["cashback"],
        occurredAtEpochMs: Date.UTC(2026, 6, 7),
      }),
      tx({
        id: "b",
        amountMinor: 30000,
        categoryId: "bills",
        tags: ["bill_payment"],
        occurredAtEpochMs: Date.UTC(2026, 6, 8),
      }),
    ];
    expect(monthlyBurn(rows, startMs, endMs)).toBe(75000);
  });

  it("computes percent change", () => {
    expect(percentChange(110, 100)).toBe(10);
    expect(percentChange(0, 0)).toBe(0);
    expect(percentChange(50, 0)).toBeNull();
  });

  it("projects month spend from day-of-month pace", () => {
    const now = new Date(2026, 6, 10);
    expect(projectedMonthSpend(100000, now, 2026, 6)).toBe(310000);
    expect(projectedMonthSpend(100000, now, 2026, 5)).toBe(100000);
  });

  it("projects using the IST day at 00:30 IST on the 1st", () => {
    const now = new Date(Date.UTC(2026, 6, 31, 19, 0)); // 2026-08-01 00:30 IST
    expect(projectedMonthSpend(100000, now, 2026, 7)).toBe(3100000); // day 1 of 31
    expect(projectedMonthSpend(100000, now, 2026, 6)).toBe(100000); // July is no longer current
  });

  it("marks category burns over, at_risk, and on_track", () => {
    const now = new Date(2026, 6, 10);
    const burns = categoryBurns(
      [
        { categoryId: "dining", amountMinor: 600000 },
        { categoryId: "groceries", amountMinor: 200000 },
        { categoryId: "transport", amountMinor: 50000 },
      ],
      [
        { categoryId: "dining", amountMinor: 500000 },
        { categoryId: "groceries", amountMinor: 500000 },
        { categoryId: "transport", amountMinor: 200000 },
      ],
      now,
      2026,
      6
    );
    expect(burns.find((row) => row.categoryId === "dining")?.status).toBe("over");
    expect(burns.find((row) => row.categoryId === "groceries")?.status).toBe("at_risk");
    expect(burns.find((row) => row.categoryId === "transport")?.status).toBe("on_track");
    expect(budgetExceptions(burns).map((row) => row.categoryId)).toEqual([
      "dining",
      "groceries",
    ]);
  });

  it("builds a six-month spend series", () => {
    const now = new Date(2026, 6, 15);
    const rows = [
      tx({ id: "1", amountMinor: 10000, occurredAtEpochMs: Date.UTC(2026, 6, 5) }),
      tx({ id: "2", amountMinor: 20000, occurredAtEpochMs: Date.UTC(2026, 5, 5) }),
    ];
    const series = monthlySpendSeries(rows, now, 6);
    expect(series).toHaveLength(6);
    expect(series[5]?.amountMinor).toBe(10000);
    expect(series[4]?.amountMinor).toBe(20000);
  });
  it("excludes TRANSFER from monthly burn", () => {
    const { startMs, endMs } = monthBounds(2026, 6);
    const rows = [
      tx({ id: "1", amountMinor: 45000, occurredAtEpochMs: Date.UTC(2026, 6, 5) }),
      tx({
        id: "2",
        amountMinor: 20000,
        type: "TRANSFER",
        occurredAtEpochMs: Date.UTC(2026, 6, 8),
      }),
    ];
    expect(monthlyBurn(rows, startMs, endMs)).toBe(45000);
  });
});

describe("categoryBudgets", () => {
  it("upserts and totals budgets", () => {
    const first = upsertBudget([], "dining", 500000);
    const second = upsertBudget(first, "groceries", 300000);
    const replaced = upsertBudget(second, "dining", 400000);
    expect(totalBudgetMinor(replaced)).toBe(700000);
    expect(upsertBudget(replaced, "dining", 0)).toEqual([
      { categoryId: "groceries", amountMinor: 300000 },
    ]);
    expect(upsertBudget([], "income", 100000)).toEqual([]);
    expect(upsertBudget([], "refund", 100000)).toEqual([]);
    expect(upsertBudget([], "pets", 100000)).toEqual([
      { categoryId: "pets", amountMinor: 100000 },
    ]);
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
