import { describe, expect, it } from "vitest";
import { detailsFromAccount, validateAccountForm, type AccountFormInput } from "./accountForm";
import type { SyncAccount } from "../api/types";

const card: AccountFormInput = {
  displayName: "Sample Card",
  bankCode: " hdfc ",
  kind: "CREDIT_CARD",
  lastDigits: "1234",
  creditLimitText: "3,00,000",
  statementDayText: "15",
  utilizationText: "",
  isArchived: false,
  isApproved: true,
  rewardBaseBps: 50,
  colorHex: "#8E2C59",
};

describe("validateAccountForm", () => {
  it("builds the phone payload and keeps stored reward and colour values", () => {
    const result = validateAccountForm(card);
    expect(result.errors).toEqual({});
    expect(result.details).toEqual({
      displayName: "Sample Card",
      kind: "CREDIT_CARD",
      bankCode: "HDFC",
      lastDigits: "1234",
      creditLimitMinor: 30000000,
      rewardBaseBps: 50,
      isArchived: false,
      isApproved: true,
      statementDay: 15,
      colorHex: "#8E2C59",
      utilizationTargetPercent: null,
    });
  });

  it("requires a credit limit above zero for a credit card", () => {
    expect(validateAccountForm({ ...card, creditLimitText: "" }).errors.creditLimit).toBeDefined();
    expect(validateAccountForm({ ...card, creditLimitText: "0" }).errors.creditLimit).toBeDefined();
  });

  it("drops card-only fields for a bank account", () => {
    const result = validateAccountForm({
      ...card,
      kind: "BANK",
      creditLimitText: "5000",
      statementDayText: "40",
      utilizationText: "90",
    });
    expect(result.errors).toEqual({});
    expect(result.details?.creditLimitMinor).toBeNull();
    expect(result.details?.statementDay).toBeNull();
    expect(result.details?.utilizationTargetPercent).toBeNull();
  });

  it("accepts a usage target of 0 (off) and rejects out-of-range values", () => {
    expect(validateAccountForm({ ...card, utilizationText: "0" }).details?.utilizationTargetPercent).toBe(0);
    expect(validateAccountForm({ ...card, utilizationText: "101" }).errors.utilization).toBeDefined();
  });

  it("rejects a bill day outside 1 to 31 and digits that are not 3 to 6", () => {
    expect(validateAccountForm({ ...card, statementDayText: "32" }).errors.statementDay).toBeDefined();
    expect(validateAccountForm({ ...card, lastDigits: "12a4" }).errors.lastDigits).toBeDefined();
  });
});

describe("detailsFromAccount", () => {
  it("copies the stored card so an archive can be undone", () => {
    const stored: SyncAccount = {
      id: "acc-1",
      displayName: "Sample Card",
      kind: "CREDIT_CARD",
      bankCode: "AXIS",
      lastDigits: "3391",
      currencyCode: "INR",
      creditLimitMinor: 1300000,
      rewardBaseBps: 40,
      rewardCategoryJson: null,
      colorHex: null,
      isArchived: false,
      isApproved: true,
      updatedAtEpochMs: 1,
      deletedAtEpochMs: null,
      statementDay: 8,
    };
    expect(detailsFromAccount(stored)).toMatchObject({
      bankCode: "AXIS",
      creditLimitMinor: 1300000,
      rewardBaseBps: 40,
      isArchived: false,
      statementDay: 8,
    });
  });
});
