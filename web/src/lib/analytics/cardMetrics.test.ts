import { describe, expect, it } from "vitest";
import type { SyncAccount, SyncStatement, SyncTransaction } from "../api/types";
import { buildCardStack, compareCardAttention, spendMtdForAccount } from "./cardMetrics";

function account(overrides: Partial<SyncAccount> = {}): SyncAccount {
  return {
    id: "acc-1",
    displayName: "HDFC Millennia",
    kind: "CREDIT_CARD",
    bankCode: "HDFC",
    lastDigits: "1234",
    currencyCode: "INR",
    creditLimitMinor: 200_000_00,
    rewardBaseBps: null,
    rewardCategoryJson: null,
    colorHex: null,
    isArchived: false,
    isApproved: true,
    updatedAtEpochMs: 1,
    deletedAtEpochMs: null,
    ...overrides,
  };
}

function statement(overrides: Partial<SyncStatement> = {}): SyncStatement {
  return {
    id: "st-1",
    accountId: "acc-1",
    totalDueMinor: 50_000_00,
    minimumDueMinor: 2_500_00,
    dueDateEpochMs: Date.UTC(2026, 6, 20),
    statementDateEpochMs: Date.UTC(2026, 6, 1),
    paidMinor: 10_000_00,
    status: "OPEN",
    updatedAtEpochMs: 1,
    deletedAtEpochMs: null,
    ...overrides,
  };
}

function txn(overrides: Partial<SyncTransaction> = {}): SyncTransaction {
  return {
    id: "tx-1",
    sourceBankCode: "HDFC",
    type: "DEBIT",
    amountMinor: 1_000_00,
    currencyCode: "INR",
    channel: "UPI",
    instrumentType: "CREDIT_CARD",
    instrumentLastDigits: "1234",
    merchantName: "Cafe",
    reference: null,
    availableBalanceMinor: null,
    occurredAtEpochMs: Date.UTC(2026, 6, 10),
    createdAtEpochMs: 1,
    updatedAtEpochMs: 1,
    deletedAtEpochMs: null,
    categoryId: "food",
    accountId: "acc-1",
    transferCounterpartyAccountId: null,
    ...overrides,
  };
}

describe("buildCardStack", () => {
  it("exposes limit usage, available credit, billing and due dates", () => {
    const now = new Date(Date.UTC(2026, 6, 15));
    const actual = buildCardStack([account()], [statement()], [txn()], now);
    expect(actual).toHaveLength(1);
    const row = actual[0];
    expect(row.outstandingMinor).toBe(40_000_00);
    expect(row.availableMinor).toBe(160_000_00);
    expect(row.utilizationPct).toBe(20);
    expect(row.nextDueEpochMs).toBe(Date.UTC(2026, 6, 20));
    expect(row.statementDateEpochMs).toBe(Date.UTC(2026, 6, 1));
    expect(row.spendMtdMinor).toBe(1_000_00);
  });
});

describe("compareCardAttention", () => {
  it("orders overdue and high usage ahead of quiet cards", () => {
    const quiet = buildCardStack(
      [account({ id: "quiet", displayName: "Quiet" })],
      [],
      [],
      new Date(Date.UTC(2026, 6, 15))
    )[0];
    const hot = buildCardStack(
      [account({ id: "hot", displayName: "Hot", creditLimitMinor: 100_00 })],
      [statement({ accountId: "hot", totalDueMinor: 95_00, paidMinor: 0, status: "OVERDUE" })],
      [],
      new Date(Date.UTC(2026, 6, 15))
    )[0];
    expect(compareCardAttention(hot, quiet)).toBeLessThan(0);
  });
});

describe("spendMtdForAccount", () => {
  it("sums only active debit spend for the account in range", () => {
    const startMs = Date.UTC(2026, 6, 1);
    const endMs = Date.UTC(2026, 7, 1);
    const actual = spendMtdForAccount(
      "acc-1",
      [
        txn({ id: "a", amountMinor: 500_00 }),
        txn({ id: "b", amountMinor: 200_00, type: "CREDIT" }),
        txn({ id: "c", amountMinor: 300_00, accountId: "acc-2" }),
        txn({ id: "d", amountMinor: 100_00, deletedAtEpochMs: 2 }),
      ],
      startMs,
      endMs
    );
    expect(actual).toBe(500_00);
  });
});
