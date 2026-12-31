import { describe, expect, it } from "vitest";
import type { SyncTransaction } from "../api/types";
import { istEpochMs } from "./istTime";
import { checkDraft, draftFromRow, editFromDraft, hasDraftErrors, openDraft, refreshedDraft } from "./spendDraft";

function tx(partial: Partial<SyncTransaction> & Pick<SyncTransaction, "id">): SyncTransaction {
  return {
    sourceBankCode: "SBI",
    type: "DEBIT",
    amountMinor: 10000,
    currencyCode: "INR",
    channel: "UPI",
    instrumentType: "CARD",
    instrumentLastDigits: null,
    merchantName: "Synthetic Merchant",
    reference: null,
    availableBalanceMinor: null,
    occurredAtEpochMs: istEpochMs("2026-12-10", "12:00"),
    createdAtEpochMs: 1,
    updatedAtEpochMs: 5,
    deletedAtEpochMs: null,
    categoryId: "dining",
    accountId: "acc-1",
    transferCounterpartyAccountId: null,
    tags: [],
    ...partial,
  } as SyncTransaction;
}

const NOW: number = istEpochMs("2026-12-30", "18:42");

describe("an open edit form", () => {
  it("is refilled when its row changes, and saves against the version it was filled from", () => {
    const row: SyncTransaction = tx({ id: "t3" });
    const open = openDraft(row);
    expect(refreshedDraft(open, { ...row })).toBeNull();
    const recategorised: SyncTransaction = { ...row, categoryId: "travel", updatedAtEpochMs: 9 };
    expect(refreshedDraft(open, recategorised)?.draft.categoryId).toBe("travel");
    expect(editFromDraft(open.base, open.draft, checkDraft(open.draft, NOW)).updatedAtEpochMs).toBe(5);
  });
});

describe("spend draft validation", () => {
  it("accepts a valid edit and keeps fields the form does not show", () => {
    const row: SyncTransaction = tx({ id: "t1", note: "old note", tags: ["statement_only"], accountId: "acc-1" });
    const draft = { ...draftFromRow(row), amount: "1,250.50", merchant: "  Corner Store ", note: "" };
    const checked = checkDraft(draft, NOW);
    expect(hasDraftErrors(checked.errors)).toBe(false);
    const edit = editFromDraft(row, draft, checked);
    expect(edit.amountMinor).toBe(125050);
    expect(edit.merchantName).toBe("Corner Store");
    expect(edit.note).toBeNull();
    expect(edit.tags).toEqual(["statement_only"]);
    expect(edit.updatedAtEpochMs).toBe(row.updatedAtEpochMs);
  });

  it("refuses future dates, zero amounts, and digits that are not 3 to 6 numbers", () => {
    const row: SyncTransaction = tx({ id: "t2" });
    const base = draftFromRow(row);
    expect(checkDraft({ ...base, date: "2027-01-01" }, NOW).errors.date).toBe("Choose today or an earlier date.");
    expect(checkDraft({ ...base, amount: "0" }, NOW).errors.amount).toBeDefined();
    expect(checkDraft({ ...base, amount: "12.345" }, NOW).errors.amount).toBeDefined();
    expect(checkDraft({ ...base, digits: "12" }, NOW).errors.digits).toBe("Enter 3 to 6 numbers.");
    expect(checkDraft({ ...base, digits: "5012" }, NOW).errors).toEqual({});
  });

  it("keeps the transfer destination only for transfers", () => {
    const row: SyncTransaction = tx({ id: "t3", transferCounterpartyAccountId: "acc-2" });
    const debit = draftFromRow(row);
    expect(editFromDraft(row, debit, checkDraft(debit, NOW)).transferCounterpartyAccountId).toBeNull();
    const transfer = { ...debit, type: "TRANSFER" };
    expect(editFromDraft(row, transfer, checkDraft(transfer, NOW)).transferCounterpartyAccountId).toBe("acc-2");
  });
});
