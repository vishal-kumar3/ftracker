import { describe, expect, it } from "vitest";
import type { SyncAccount, SyncStatement, SyncTransaction } from "../api/types";
import { daysUntilDue, greetingFor, homeDues, homeMonth, HOME_BAR_LIMIT, istDateParts, istDayMonth, istYearMonthValue, previousMonthNameOf, spendSinceMinor } from "./homeSummary";

const NOW_MS: number = Date.parse("2026-12-30T13:12:00Z");

function tx(partial: Partial<SyncTransaction>): SyncTransaction {
  return {
    id: "t",
    sourceBankCode: null,
    type: "DEBIT",
    amountMinor: 0,
    currencyCode: "INR",
    channel: "UPI",
    instrumentType: "CARD",
    instrumentLastDigits: null,
    merchantName: null,
    reference: null,
    availableBalanceMinor: null,
    occurredAtEpochMs: Date.parse("2026-12-10T06:30:00Z"),
    createdAtEpochMs: 0,
    updatedAtEpochMs: 0,
    deletedAtEpochMs: null,
    categoryId: "dining",
    accountId: "acc-regalia",
    transferCounterpartyAccountId: null,
    tags: [],
    ...partial,
  };
}

function statement(partial: Partial<SyncStatement>): SyncStatement {
  return {
    id: "s",
    accountId: "acc-regalia",
    totalDueMinor: 0,
    minimumDueMinor: null,
    dueDateEpochMs: Date.parse("2027-01-04T00:00:00+05:30"),
    statementDateEpochMs: null,
    paidMinor: 0,
    status: "UNPAID",
    updatedAtEpochMs: 0,
    deletedAtEpochMs: null,
    ...partial,
  };
}

function account(id: string, displayName: string): SyncAccount {
  return { id, displayName } as SyncAccount;
}

describe("greetingFor", () => {
  it("names the weekday and part of day in IST", () => {
    expect(greetingFor(NOW_MS)).toBe("Wednesday evening");
    expect(greetingFor(Date.parse("2026-12-30T03:00:00Z"))).toBe("Wednesday morning");
    expect(greetingFor(Date.parse("2026-12-30T18:45:00Z"))).toBe("Thursday night");
  });

  it("gives IST calendar labels", () => {
    expect(istDayMonth(Date.parse("2026-12-27T20:00:00Z"))).toBe("28 December");
    expect(istDayMonth(Date.parse("2026-12-27T20:00:00Z"), true)).toBe("28 Dec");
    expect(istDateParts(NOW_MS)).toMatchObject({ weekday: "Wednesday", day: 30, monthIndex: 11, monthName: "December" });
    expect(previousMonthNameOf(NOW_MS)).toBe("November");
    expect(previousMonthNameOf(Date.parse("2027-01-10T06:00:00Z"))).toBe("December");
    expect(istYearMonthValue(NOW_MS)).toBe("2026-12");
    expect(istYearMonthValue(Date.parse("2027-01-01T00:05:00+05:30"))).toBe("2027-01");
  });
});

describe("spendSinceMinor", () => {
  it("counts only this card's spend after the statement date", () => {
    const statementMs: number = Date.parse("2026-12-15T00:00:00+05:30");
    const rows: SyncTransaction[] = [
      tx({ id: "before", amountMinor: 10_000, occurredAtEpochMs: statementMs - 1 }),
      tx({ id: "after", amountMinor: 324_700, occurredAtEpochMs: statementMs + 1000 }),
      tx({ id: "other", amountMinor: 50_000, accountId: "acc-ace", occurredAtEpochMs: statementMs + 1000 }),
    ];
    expect(spendSinceMinor(rows, "acc-regalia", statementMs)).toBe(324_700);
  });
});

describe("daysUntilDue", () => {
  it("counts whole IST days", () => {
    expect(daysUntilDue(Date.parse("2027-01-04T00:00:00+05:30"), NOW_MS)).toBe(5);
  });
});

describe("homeMonth", () => {
  it("nets refunds into the total and keeps them out of the category bars", () => {
    const rows: SyncTransaction[] = [
      tx({ id: "a", amountMinor: 100_000, categoryId: "dining" }),
      tx({ id: "b", amountMinor: 50_000, categoryId: null }),
      tx({ id: "c", type: "CREDIT", amountMinor: 20_000, categoryId: "shopping", tags: ["refund"] }),
      tx({ id: "old", amountMinor: 999_900, occurredAtEpochMs: Date.parse("2026-11-20T06:30:00Z") }),
    ];
    const month = homeMonth(rows, [{ categoryId: "dining", amountMinor: 80_000 }], NOW_MS);
    expect(month.totalMinor).toBe(130_000);
    expect(month.refundsMinor).toBe(20_000);
    expect(month.bars.map((bar) => [bar.categoryId, bar.spentMinor, bar.capMinor])).toEqual([
      ["dining", 100_000, 80_000],
      [null, 50_000, null],
    ]);
  });

  it("folds categories past the bar limit into a count and total", () => {
    const rows: SyncTransaction[] = Array.from({ length: HOME_BAR_LIMIT + 2 }, (_, i) =>
      tx({ id: `r${i}`, amountMinor: (i + 1) * 100, categoryId: `cat${i}` })
    );
    const month = homeMonth(rows, [], NOW_MS);
    expect(month.bars).toHaveLength(HOME_BAR_LIMIT);
    expect(month.moreCount).toBe(2);
    expect(month.moreMinor).toBe(100 + 200);
  });
});

describe("homeDues", () => {
  it("sums unpaid balances, puts the earliest bill first and leaves paid bills out", () => {
    const statements: SyncStatement[] = [
      statement({ id: "ace", accountId: "acc-ace", totalDueMinor: 1_390_200, paidMinor: 500_000, dueDateEpochMs: Date.parse("2027-01-08T00:00:00+05:30") }),
      statement({ id: "regalia", totalDueMinor: 2_502_400 }),
      statement({ id: "old", accountId: "acc-old", totalDueMinor: 40_000, status: "PAID", paidMinor: 40_000 }),
    ];
    const accounts: SyncAccount[] = [account("acc-regalia", "Regalia Gold"), account("acc-ace", "Sample Ace")];
    const dues = homeDues(statements, accounts, NOW_MS);
    expect(dues.cardCount).toBe(2);
    expect(dues.totalOutstandingMinor).toBe(2_502_400 + 890_200);
    expect(dues.hero?.statement.id).toBe("regalia");
    expect(dues.hero?.account?.displayName).toBe("Regalia Gold");
    expect(dues.others.map((item) => item.statement.id)).toEqual(["ace"]);
  });

  it("has no hero when every bill is paid", () => {
    const dues = homeDues([statement({ status: "PAID", paidMinor: 100, totalDueMinor: 100 })], [], NOW_MS);
    expect(dues).toEqual({ totalOutstandingMinor: 0, cardCount: 0, hero: null, others: [] });
  });
});
