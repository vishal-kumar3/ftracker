import { describe, expect, it } from "vitest";
import type { SyncTransaction } from "../api/types";
import { monthBounds } from "./aggregates";
import {
  applyDashboardFilters,
  DEFAULT_DASHBOARD_FILTERS,
  datesToMonthPreset,
  monthPresetToDates,
  previousEqualRange,
  resolveDateBounds,
  sumPeriodTotals,
  topMerchantsByDebit,
  uniqueMerchantNames,
} from "./dashboardFilters";

describe("resolveDateBounds (IST)", () => {
  it("matches monthBounds for a month preset", () => {
    expect(
      resolveDateBounds({ ...DEFAULT_DASHBOARD_FILTERS, ...monthPresetToDates("2026-12") })
    ).toEqual(monthBounds(2026, 11));
  });

  it("spans exactly 24h from 00:00 IST for a single day", () => {
    const { startMs, endMs } = resolveDateBounds({
      ...DEFAULT_DASHBOARD_FILTERS,
      dateFrom: "2026-03-08",
      dateTo: "2026-03-08",
    });
    expect(startMs).toBe(Date.UTC(2026, 2, 7, 18, 30));
    expect(endMs).toBe(Date.UTC(2026, 2, 8, 18, 30));
  });
});

function tx(partial: Partial<SyncTransaction> & Pick<SyncTransaction, "id">): SyncTransaction {
  return {
    sourceBankCode: "SBI",
    type: "DEBIT",
    amountMinor: 10000,
    currencyCode: "INR",
    channel: "UPI",
    instrumentType: "ACCOUNT",
    instrumentLastDigits: "7310",
    merchantName: "amazon",
    reference: "1",
    availableBalanceMinor: null,
    occurredAtEpochMs: new Date(2026, 3, 10).getTime(),
    createdAtEpochMs: 1,
    updatedAtEpochMs: 1,
    deletedAtEpochMs: null,
    categoryId: "shopping",
    accountId: "acc-a",
    transferCounterpartyAccountId: null,
    descriptionRaw: "UPI/DR/1/amazon",
    ...partial,
  };
}

describe("dashboardFilters", () => {
  it("filters by accounts, merchants, and date range", () => {
    const rows = [
      tx({ id: "1", merchantName: "amazon", accountId: "acc-a" }),
      tx({
        id: "2",
        merchantName: "zomato",
        accountId: "acc-b",
        occurredAtEpochMs: new Date(2026, 4, 1).getTime(),
      }),
      tx({ id: "3", merchantName: "amazon", accountId: "acc-b" }),
    ];
    const filtered = applyDashboardFilters(rows, {
      searchQuery: "",
      categoryFilter: "all",
      uncategorizedOnly: false,
      accountIds: ["acc-a", "acc-b"],
      merchantNames: ["amazon"],
      dateFrom: "2026-04-01",
      dateTo: "2026-04-30",
    });
    expect(filtered.map((row) => row.id)).toEqual(["1", "3"]);
  });

  it("computes totals and top merchants", () => {
    const rows = [
      tx({ id: "1", type: "DEBIT", amountMinor: 500, merchantName: "A" }),
      tx({ id: "2", type: "DEBIT", amountMinor: 300, merchantName: "B" }),
      tx({ id: "3", type: "CREDIT", amountMinor: 1000, merchantName: "salary" }),
      tx({ id: "4", type: "DEBIT", amountMinor: 200, merchantName: "A" }),
    ];
    const totals = sumPeriodTotals(rows);
    expect(totals.debitMinor).toBe(1000);
    expect(totals.creditMinor).toBe(1000);
    expect(totals.netMinor).toBe(0);
    expect(topMerchantsByDebit(rows, 1)[0]).toMatchObject({
      merchantName: "A",
      amountMinor: 700,
      count: 2,
    });
    expect(uniqueMerchantNames(rows)).toEqual(["A", "B", "salary"]);
  });

  it("maps month presets to dates and back", () => {
    const dates = monthPresetToDates("2026-04");
    expect(dates.dateFrom).toBe("2026-04-01");
    expect(dates.dateTo).toBe("2026-04-30");
    expect(datesToMonthPreset(dates.dateFrom, dates.dateTo)).toBe("2026-04");
    expect(previousEqualRange("2026-04-01", "2026-04-30")).toEqual({
      dateFrom: "2026-03-02",
      dateTo: "2026-03-31",
    });
  });
});
