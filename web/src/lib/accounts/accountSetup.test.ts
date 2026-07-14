import { describe, expect, it } from "vitest";
import { accountNeedsSetup, defaultAccountDisplayName } from "./accountSetup";
import type { SyncAccount } from "../api/types";

function account(patch: Partial<SyncAccount>): SyncAccount {
  return {
    id: "a1",
    displayName: "HDFC ••••1234",
    kind: "CREDIT_CARD",
    bankCode: "HDFC",
    lastDigits: "1234",
    currencyCode: "INR",
    creditLimitMinor: null,
    rewardBaseBps: null,
    rewardCategoryJson: null,
    colorHex: null,
    isArchived: false,
    updatedAtEpochMs: 1,
    deletedAtEpochMs: null,
    ...patch,
  };
}

describe("accountNeedsSetup", () => {
  it("flags auto default names and clears after rename", () => {
    expect(defaultAccountDisplayName("HDFC", "CREDIT_CARD", "1234")).toBe("HDFC ••••1234");
    expect(accountNeedsSetup(account({}))).toBe(true);
    expect(accountNeedsSetup(account({ displayName: "HDFC Millennia" }))).toBe(false);
  });
});
