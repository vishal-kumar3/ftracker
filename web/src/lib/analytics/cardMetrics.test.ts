import { describe, expect, it } from "vitest";
import type { SyncAccount, SyncStatement, SyncTransaction } from "../api/types";
import {
  buildCardStack,
  compareCardAttention,
  estimateRewardsMinor,
  isAboveUtilizationTargetMinor,
  spendMtdForAccount,
} from "./cardMetrics";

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
  it("keeps billed floor when txn net is below statement outstanding", () => {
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

  it("mirrors the phone's utilization target (default 30, 0 = off, exact threshold)", () => {
    const now = new Date(Date.UTC(2026, 6, 15));
    const under = buildCardStack([account()], [statement()], [txn()], now)[0];
    expect(under.utilizationTargetPercent).toBe(30);
    expect(under.isAboveUtilizationTarget).toBe(false);
    const tight = buildCardStack([account({ utilizationTargetPercent: 20 })], [statement()], [txn()], now)[0];
    expect(tight.isAboveUtilizationTarget).toBe(true);
    const off = buildCardStack([account({ utilizationTargetPercent: 0 })], [statement()], [txn()], now)[0];
    expect(off.utilizationTargetPercent).toBeNull();
    expect(off.isAboveUtilizationTarget).toBe(false);
    expect(isAboveUtilizationTargetMinor(2_999_999, 10_000_000, 30)).toBe(false);
    expect(isAboveUtilizationTargetMinor(3_000_000, 10_000_000, 30)).toBe(true);
  });

  it("raises usage when debit net exceeds statement outstanding", () => {
    const now = new Date(Date.UTC(2026, 6, 15));
    const actual = buildCardStack(
      [account()],
      [statement()],
      [txn({ id: "big", amountMinor: 55_000_00 })],
      now
    );
    const row = actual[0];
    expect(row.outstandingMinor).toBe(40_000_00);
    expect(row.availableMinor).toBe(145_000_00);
    expect(row.utilizationPct).toBe(28);
  });

  it("uses net debit minus credit when there is no open statement", () => {
    const now = new Date(Date.UTC(2026, 6, 15));
    const actual = buildCardStack(
      [account()],
      [],
      [
        txn({ id: "d", amountMinor: 10_000_00 }),
        txn({ id: "c", amountMinor: 2_000_00, type: "CREDIT" }),
      ],
      now
    );
    const row = actual[0];
    expect(row.outstandingMinor).toBeNull();
    expect(row.availableMinor).toBe(192_000_00);
    expect(row.utilizationPct).toBe(4);
  });

  it("prefers latest bank-reported available balance", () => {
    const now = new Date(Date.UTC(2026, 6, 15));
    const actual = buildCardStack(
      [account()],
      [statement()],
      [
        txn({ id: "old", amountMinor: 55_000_00, occurredAtEpochMs: Date.UTC(2026, 6, 8) }),
        txn({
          id: "bal",
          amountMinor: 100_00,
          availableBalanceMinor: 150_000_00,
          occurredAtEpochMs: Date.UTC(2026, 6, 12),
        }),
      ],
      now
    );
    const row = actual[0];
    expect(row.availableMinor).toBe(150_000_00);
    expect(row.utilizationPct).toBe(25);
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

  it("nets refund credits on the same account", () => {
    const startMs = Date.UTC(2026, 6, 1);
    const endMs = Date.UTC(2026, 7, 1);
    const actual = spendMtdForAccount(
      "acc-1",
      [
        txn({ id: "a", amountMinor: 500_00 }),
        txn({
          id: "r",
          amountMinor: 100_00,
          type: "CREDIT",
          tags: ["refund"],
        }),
      ],
      startMs,
      endMs
    );
    expect(actual).toBe(400_00);
  });
});

describe("estimateRewardsMinor", () => {
  it("skips repayment, bill_payment, duplicate and deleted debits", () => {
    const startMs = Date.UTC(2026, 6, 1);
    const endMs = Date.UTC(2026, 7, 1);
    const actual = estimateRewardsMinor(
      account({ rewardBaseBps: 100 }),
      [
        txn({ id: "a", amountMinor: 1_000_00 }),
        txn({ id: "r", amountMinor: 1_000_00, tags: ["repayment"] }),
        txn({ id: "b", amountMinor: 1_000_00, tags: ["bill_payment"] }),
        txn({ id: "d", amountMinor: 1_000_00, isPossibleDuplicate: true }),
        txn({ id: "x", amountMinor: 1_000_00, deletedAtEpochMs: 2 }),
      ],
      startMs,
      endMs
    );
    expect(actual).toBe(1_000);
  });
});
