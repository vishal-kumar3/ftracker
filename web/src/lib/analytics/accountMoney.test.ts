import { describe, expect, it } from "vitest";
import type { SyncStatement, SyncTransaction } from "../api/types";
import { bankMoneyInOut } from "./accountMoney";
import { outstandingMinor, partPaymentError } from "./paymentMath";

function row(overrides: Partial<SyncTransaction>): SyncTransaction {
  return {
    id: "t",
    sourceBankCode: "SBI",
    type: "DEBIT",
    amountMinor: 10000,
    currencyCode: "INR",
    channel: "UPI",
    instrumentType: "ACCOUNT",
    instrumentLastDigits: "1234",
    merchantName: "Synthetic",
    reference: null,
    availableBalanceMinor: null,
    occurredAtEpochMs: 1_000,
    createdAtEpochMs: 1_000,
    updatedAtEpochMs: 1_000,
    deletedAtEpochMs: null,
    categoryId: null,
    accountId: "acc",
    transferCounterpartyAccountId: null,
    ...overrides,
  };
}

describe("bankMoneyInOut", () => {
  it("sums credits and debits inside the period and skips duplicates and deleted rows", () => {
    const rows: SyncTransaction[] = [
      row({ id: "in", type: "CREDIT", amountMinor: 500000 }),
      row({ id: "out", type: "DEBIT", amountMinor: 120000 }),
      row({ id: "dup", type: "DEBIT", amountMinor: 999, isPossibleDuplicate: true }),
      row({ id: "gone", type: "DEBIT", amountMinor: 999, deletedAtEpochMs: 5 }),
      row({ id: "late", type: "DEBIT", amountMinor: 999, occurredAtEpochMs: 9_000 }),
    ];
    expect(bankMoneyInOut(rows, 0, 5_000)).toEqual({ inMinor: 500000, outMinor: 120000 });
  });
});

describe("payment math", () => {
  const statement: Pick<SyncStatement, "totalDueMinor" | "paidMinor"> = { totalDueMinor: 1_300_000, paidMinor: 500_000 };

  it("reports what is still owed and never below zero", () => {
    expect(outstandingMinor(statement)).toBe(800_000);
    expect(outstandingMinor({ totalDueMinor: 100, paidMinor: 500 })).toBe(0);
  });

  it("accepts a part payment only from 1 paisa up to the outstanding amount", () => {
    expect(partPaymentError(1, 800_000)).toBeNull();
    expect(partPaymentError(800_000, 800_000)).toBeNull();
    expect(partPaymentError(800_001, 800_000)).not.toBeNull();
    expect(partPaymentError(0, 800_000)).not.toBeNull();
    expect(partPaymentError(null, 800_000)).not.toBeNull();
  });
});
