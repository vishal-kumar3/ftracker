import { describe, expect, it } from "vitest";
import { accountNeedsApproval, defaultAccountDisplayName } from "./accountSetup";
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
    isApproved: false,
    updatedAtEpochMs: 1,
    deletedAtEpochMs: null,
    ...patch,
  };
}

describe("accountNeedsApproval", () => {
  it("flags unapproved active accounts", () => {
    expect(defaultAccountDisplayName("HDFC", "CREDIT_CARD", "1234")).toBe("HDFC ••••1234");
    expect(accountNeedsApproval(account({}))).toBe(true);
    expect(accountNeedsApproval(account({ isApproved: true }))).toBe(false);
    expect(accountNeedsApproval(account({ isArchived: true }))).toBe(false);
    expect(accountNeedsApproval(account({ deletedAtEpochMs: 2 }))).toBe(false);
  });
});
