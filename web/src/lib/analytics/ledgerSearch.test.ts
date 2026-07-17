import { describe, expect, it } from "vitest";
import type { SyncTransaction } from "../api/types";
import { matchesLedgerSearch } from "./ledgerSearch";

function row(partial: Partial<SyncTransaction>): SyncTransaction {
  return {
    id: "1",
    sourceBankCode: "HDFC",
    type: "DEBIT",
    amountMinor: 100,
    currencyCode: "INR",
    channel: "UPI",
    instrumentType: "CREDIT_CARD",
    instrumentLastDigits: "4321",
    merchantName: "BIGBASKET",
    reference: "412839",
    availableBalanceMinor: null,
    occurredAtEpochMs: 1,
    createdAtEpochMs: 1,
    updatedAtEpochMs: 1,
    deletedAtEpochMs: null,
    categoryId: null,
    accountId: null,
    transferCounterpartyAccountId: null,
    descriptionRaw: null,
    ...partial,
  };
}

describe("matchesLedgerSearch", () => {
  it("matches empty query and merchant/reference/bank/digits/raw", () => {
    const sample = row({ descriptionRaw: "UPI/DR/1/amazon pay" });
    expect(matchesLedgerSearch(sample, "")).toBe(true);
    expect(matchesLedgerSearch(sample, "  big  ")).toBe(true);
    expect(matchesLedgerSearch(sample, "412839")).toBe(true);
    expect(matchesLedgerSearch(sample, "hdfc")).toBe(true);
    expect(matchesLedgerSearch(sample, "4321")).toBe(true);
    expect(matchesLedgerSearch(sample, "amazon pay")).toBe(true);
    expect(matchesLedgerSearch(sample, "zomato")).toBe(false);
  });

  it("matches note and tags", () => {
    const sample = row({ note: "Client dinner", tags: ["work", "reimburse"] });
    expect(matchesLedgerSearch(sample, "client")).toBe(true);
    expect(matchesLedgerSearch(sample, "reimburse")).toBe(true);
    expect(matchesLedgerSearch(sample, "personal")).toBe(false);
  });
});
