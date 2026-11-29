import { describe, expect, it } from "vitest";
import type { SyncAccount, SyncRewardEntry, SyncTransaction } from "../api/types";
import fixture from "./rewards.fixture.json";
import {
  cardRewards,
  combinedRewardsThisMonth,
  combineRewards,
  formatRatePct,
  latestStatementSummary,
  parsePointValueInput,
  pointsValueMinor,
  rewardBalanceAt,
  rewardsPeriod,
  statementCost,
} from "./cardMetrics";

function account(a: (typeof fixture.accounts)[number]): SyncAccount {
  return {
    id: a.id,
    displayName: `Card ${a.id}`,
    kind: a.kind,
    bankCode: "TEST",
    lastDigits: "0000",
    currencyCode: "INR",
    creditLimitMinor: null,
    rewardBaseBps: null,
    rewardCategoryJson: null,
    colorHex: null,
    isArchived: false,
    isApproved: true,
    updatedAtEpochMs: 1,
    deletedAtEpochMs: null,
    pointValueMilliRupees: a.pointValueMilliRupees,
  };
}

function entry(e: (typeof fixture.entries)[number]): SyncRewardEntry {
  return { ...e, note: null, updatedAtEpochMs: 1 };
}

function row(r: (typeof fixture.rows)[number]): SyncTransaction {
  return {
    id: r.id,
    sourceBankCode: null,
    type: r.type,
    amountMinor: r.amountMinor,
    currencyCode: "INR",
    channel: "CARD",
    instrumentType: "CREDIT_CARD",
    instrumentLastDigits: "0000",
    merchantName: "Sample Store",
    reference: null,
    availableBalanceMinor: null,
    occurredAtEpochMs: r.occurredAtEpochMs,
    createdAtEpochMs: 1,
    updatedAtEpochMs: 1,
    deletedAtEpochMs: r.deletedAtEpochMs,
    categoryId: "shopping",
    accountId: r.accountId,
    transferCounterpartyAccountId: null,
    isPossibleDuplicate: r.isPossibleDuplicate,
    tags: r.tags,
  };
}

describe("rewards parity fixture (shared with RewardsParityTest.kt)", () => {
  const entries: SyncRewardEntry[] = fixture.entries.map(entry);
  const rows: SyncTransaction[] = fixture.rows.map(row);
  const cards = fixture.accounts.map((a) =>
    cardRewards(account(a), entries, rows, fixture.startMs, fixture.endMs, fixture.nowEpochMs)
  );

  it("matches each card", () => {
    expect(cards).toEqual(fixture.expected.cards);
  });

  it("matches the combined line", () => {
    expect(combineRewards(cards)).toEqual(fixture.expected.combined);
  });
});

describe("rewards helpers", () => {
  it("values points in whole paise and has no balance without entries", () => {
    expect(pointsValueMinor(3, 333)).toBe(99);
    expect(rewardBalanceAt([], 10)).toBeNull();
  });

  it("formats the rate with one decimal", () => {
    expect(formatRatePct(350)).toBe("3.5");
    expect(formatRatePct(0)).toBe("0.0");
  });

  it("parses rupees per point into milli-rupees", () => {
    expect(parsePointValueInput("0.25")).toBe(250);
    expect(parsePointValueInput(" 1 ")).toBe(1000);
    expect(parsePointValueInput("100")).toBe(100_000);
    expect(parsePointValueInput("")).toBeNull();
    expect(parsePointValueInput("0")).toBeUndefined();
    expect(parsePointValueInput("100.001")).toBeUndefined();
    expect(parsePointValueInput("0.2500")).toBeUndefined();
    expect(parsePointValueInput("-1")).toBeUndefined();
    expect(parsePointValueInput("abc")).toBeUndefined();
  });
});

describe("rewards period", () => {
  const base = account(fixture.accounts[0]);
  // 2026-11-29 12:00 IST
  const nowMs: number = Date.UTC(2026, 10, 29, 6, 30);

  it("uses this cycle when the statement day is known", () => {
    const p = rewardsPeriod({ ...base, statementDay: 4 }, [], nowMs);
    expect(p.label).toBe("this cycle 5 Nov–4 Dec");
    expect(p.startMs).toBe(Date.UTC(2026, 10, 5) - 19_800_000);
    expect(p.endMs).toBe(Date.UTC(2026, 11, 5) - 19_800_000);
  });

  it("falls back to the IST calendar month", () => {
    const p = rewardsPeriod({ ...base, statementDay: null }, [], nowMs);
    expect(p.label).toBe("this month");
    expect(p.startMs).toBe(Date.UTC(2026, 10, 1) - 19_800_000);
  });

  it("combines only live approved credit cards", () => {
    const rows: SyncTransaction[] = fixture.rows.map(row);
    const accounts: SyncAccount[] = [
      { ...base, id: "card-a" },
      { ...base, id: "card-b", isArchived: true },
    ];
    const inMonth = rows.map((r) => ({ ...r, occurredAtEpochMs: nowMs - 1000 }));
    const combined = combinedRewardsThisMonth(accounts, [], inMonth, nowMs);
    expect(combined.eligibleSpendMinor).toBe(1_020_000); // r1 + r5 on card-a; card-b archived
    expect(combined.cardsWithoutValue).toBe(0);
  });
});

describe("statement cost (shared fixture statementCosts)", () => {
  for (const c of fixture.statementCosts) {
    it(c.name, () => {
      expect(statementCost(c.summary, c.pointValueMilliRupees)).toEqual(c.expected);
    });
  }

  it("picks the latest period end for that card only", () => {
    const base = {
      sourceBankCode: "HDFC",
      periodStartEpochMs: 1,
      cashbackMinor: null,
      pointsEarned: null,
      pointsLabel: null,
      interestMinor: null,
      feesMinor: null,
      gstMinor: null,
      rewardEntryId: null,
      updatedAtEpochMs: 1,
    };
    const rows = [
      { ...base, id: "old", accountId: "card-a", periodEndEpochMs: 100 },
      { ...base, id: "new", accountId: "card-a", periodEndEpochMs: 300 },
      { ...base, id: "other", accountId: "card-b", periodEndEpochMs: 900 },
    ];
    expect(latestStatementSummary("card-a", rows)?.id).toBe("new");
    expect(latestStatementSummary("card-c", rows)).toBeNull();
  });
});
