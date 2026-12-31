import { describe, expect, it } from "vitest";
import type { SyncAccount } from "../api/types";
import { istEpochMs } from "./istTime";
import { newSpendBody, type NewSpend } from "./newSpend";

const NOW: number = istEpochMs("2026-12-30", "18:42");
const accounts = [{ id: "a", lastDigits: "1234" }, { id: "b", lastDigits: "9876" }] as SyncAccount[];
const base: NewSpend = {
  segment: "spent",
  receivedKind: "income",
  amountMinor: 500_00,
  merchant: "Corner Store",
  categoryId: "dining",
  accountId: "a",
  transferAccountId: "",
  date: "2026-12-30",
  channel: "UNKNOWN",
  note: "",
  tagsText: "",
};

describe("add form", () => {
  it("builds the same row the phone's Add screen would", () => {
    expect(newSpendBody({ ...base, segment: "received", receivedKind: "refund", date: "2026-12-01" }, accounts, NOW)).toMatchObject({
      type: "CREDIT",
      tags: ["refund"],
      categoryId: "income",
      instrumentLastDigits: "1234",
      occurredAtEpochMs: istEpochMs("2026-12-01", "12:00"),
    });
    expect(newSpendBody({ ...base, segment: "moved", transferAccountId: "b" }, accounts, NOW)).toMatchObject({
      type: "TRANSFER",
      merchantName: null,
      transferCounterpartyAccountId: "b",
      tags: ["own_transfer"],
    });
  });

  it("refuses a move without two accounts, and a future date", () => {
    expect(typeof newSpendBody({ ...base, segment: "moved", transferAccountId: "a" }, accounts, NOW)).toBe("string");
    expect(typeof newSpendBody({ ...base, date: "2026-12-31" }, accounts, NOW)).toBe("string");
  });
});
