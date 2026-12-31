import { describe, expect, it } from "vitest";
import type { SyncAccount, SyncCounterparty, SyncLedgerCategory, SyncMerchantRule, SyncTransaction } from "../api/types";
import { budgetPageFor, usualSpendMinor } from "./budgetRows";
import { categoryIdFromLabel, categoryReplaceBody, emojiError, labelError } from "./categoryEdits";
import { isEditablePayee, joinTargets, ownUpiAccounts, payeeStats, splitError, upiIdError } from "./payeeEdits";
import { payeeIdOfRule, ruleTextError, usualCategoryId } from "./ruleEdits";

const NOW: Date = new Date("2026-12-15T06:00:00Z");
const DEC_10: number = Date.parse("2026-12-10T06:30:00Z");
const NOV_10: number = Date.parse("2026-11-10T06:30:00Z");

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
    occurredAtEpochMs: DEC_10,
    createdAtEpochMs: 0,
    updatedAtEpochMs: 0,
    deletedAtEpochMs: null,
    categoryId: "dining",
    accountId: null,
    transferCounterpartyAccountId: null,
    tags: [],
    ...partial,
  };
}

function category(partial: Partial<SyncLedgerCategory> & Pick<SyncLedgerCategory, "id">): SyncLedgerCategory {
  return { label: partial.id, position: 0, isBuiltIn: false, updatedAtEpochMs: 0, emoji: null, ...partial };
}

function payee(partial: Partial<SyncCounterparty> & Pick<SyncCounterparty, "id">): SyncCounterparty {
  return {
    kind: "MERCHANT",
    displayName: partial.id,
    defaultCategoryId: null,
    identifiers: [],
    updatedAtEpochMs: 0,
    deletedAtEpochMs: null,
    ...partial,
  };
}

describe("ownUpiAccounts", () => {
  it("offers only live own bank accounts and debit cards", () => {
    const row = (id: string, kind: string, isOwnAccount?: boolean) =>
      ({ id, kind, isApproved: true, isArchived: false, isOwnAccount }) as SyncAccount;
    const offered = ownUpiAccounts([row("bank", "BANK"), row("card", "CREDIT_CARD"), row("other", "BANK", false)]);
    expect(offered.map((account) => account.id)).toEqual(["bank"]);
  });
});

describe("usualSpendMinor", () => {
  it("averages the months a category appears in, of the last three full months", () => {
    const usual = usualSpendMinor(
      [
        tx({ id: "nov", categoryId: "dining", amountMinor: 30_000, occurredAtEpochMs: NOV_10 }),
        tx({ id: "oct", categoryId: "dining", amountMinor: 10_000, occurredAtEpochMs: Date.parse("2026-10-10T06:30:00Z") }),
        tx({ id: "this-month", categoryId: "dining", amountMinor: 99_000, occurredAtEpochMs: DEC_10 }),
      ],
      NOW.getTime(),
    );
    expect(usual.get("dining")).toBe(20_000);
  });
});

describe("budgetPageFor", () => {
  it("puts budgeted categories first with progress, then unbudgeted spend biggest first", () => {
    const page = budgetPageFor(
      [{ categoryId: "dining", amountMinor: 600_000 }, { categoryId: "shopping", amountMinor: 100_000 }],
      [
        tx({ id: "a", categoryId: "dining", amountMinor: 450_000 }),
        tx({ id: "b", categoryId: "shopping", amountMinor: 120_000 }),
        tx({ id: "c", categoryId: "health", amountMinor: 50_000 }),
      ],
      NOW,
    );
    expect(page.rows.map((row) => row.categoryId)).toEqual(["dining", "shopping", "health"]);
    expect(page.rows[0].progress?.state).toBe("under");
    expect(page.rows[1].progress?.state).toBe("over");
    expect(page.rows[1].progress?.overMinor).toBe(20_000);
    expect(page.rows[2].capMinor).toBeNull();
    expect(page.budgetedCapMinor).toBe(700_000);
    expect(page.spentOnBudgetedMinor).toBe(570_000);
    expect(page.monthSpendMinor).toBe(620_000);
  });

  it("ignores last month, possible duplicates and deleted rows", () => {
    const page = budgetPageFor(
      [{ categoryId: "dining", amountMinor: 100_000 }],
      [
        tx({ id: "old", occurredAtEpochMs: NOV_10, amountMinor: 90_000 }),
        tx({ id: "dup", amountMinor: 10_000, isPossibleDuplicate: true }),
        tx({ id: "gone", amountMinor: 10_000, deletedAtEpochMs: 1 }),
        tx({ id: "ok", amountMinor: 30_000 }),
      ],
      NOW,
    );
    expect(page.rows[0].spentMinor).toBe(30_000);
  });
});

describe("categoryIdFromLabel", () => {
  it("slugs the label like the phone and suffixes clashes", () => {
    expect(categoryIdFromLabel("  Gym & Fitness!  ", new Set())).toBe("gym_fitness");
    expect(categoryIdFromLabel("Gym", new Set(["gym"]))).toBe("gym_2");
    expect(categoryIdFromLabel("Gym", new Set(["gym", "gym_2"]))).toBe("gym_3");
    expect(categoryIdFromLabel("!!!", new Set())).toBe("category");
  });
});

describe("category validation", () => {
  it("accepts one emoji, empty, and rejects two or long text", () => {
    expect(emojiError("")).toBeNull();
    expect(emojiError("🏋️")).toBeNull();
    expect(emojiError("👨‍👩‍👧")).toBeNull();
    expect(emojiError("☕🍺")).not.toBeNull();
    expect(emojiError("gym")).not.toBeNull();
  });

  it("limits labels to 1..64 characters after trimming", () => {
    expect(labelError("   ")).not.toBeNull();
    expect(labelError("x".repeat(64))).toBeNull();
    expect(labelError("x".repeat(65))).not.toBeNull();
  });
});

describe("categoryReplaceBody", () => {
  const rows: SyncLedgerCategory[] = [
    category({ id: "dining", label: "Dining", isBuiltIn: true, position: 0 }),
    category({ id: "gym", label: "Gym", position: 1, emoji: "🏋️" }),
    category({ id: "pets", label: "Pets", position: 2 }),
  ];

  it("adds at the end with a new slug and no emoji", () => {
    const body = categoryReplaceBody(rows, { kind: "add", label: "Cafe", emoji: null });
    expect(body).toEqual({
      categories: [
        { id: "dining", label: "Dining", position: 0, isBuiltIn: true, emoji: null },
        { id: "gym", label: "Gym", position: 1, isBuiltIn: false, emoji: "🏋️" },
        { id: "pets", label: "Pets", position: 2, isBuiltIn: false, emoji: "" },
        { id: "cafe", label: "Cafe", position: 3, isBuiltIn: false, emoji: "" },
      ],
    });
  });

  it("renames a built-in but never sets its emoji", () => {
    const body = categoryReplaceBody(rows, { kind: "update", id: "dining", label: "Eating out", emoji: "🍔" });
    expect("categories" in body && body.categories[0]).toEqual({
      id: "dining",
      label: "Eating out",
      position: 0,
      isBuiltIn: true,
      emoji: null,
    });
  });

  it("clears a custom emoji with an empty string so the phone does not keep it", () => {
    const body = categoryReplaceBody(rows, { kind: "update", id: "gym", label: "Gym", emoji: null });
    expect("categories" in body && body.categories[1].emoji).toBe("");
  });

  it("deletes a custom category and renumbers; refuses built-ins", () => {
    const deleted = categoryReplaceBody(rows, { kind: "delete", id: "gym" });
    expect("categories" in deleted && deleted.categories.map((row) => [row.id, row.position])).toEqual([
      ["dining", 0],
      ["pets", 1],
    ]);
    expect(categoryReplaceBody(rows, { kind: "delete", id: "dining" })).toEqual({
      error: "Built-in categories cannot be deleted.",
    });
  });
});

describe("rules", () => {
  const rules: SyncMerchantRule[] = [
    { id: "r1", merchantContains: "zomato", categoryId: "dining", updatedAtEpochMs: 0 },
    { id: "counterparty-6f0c", merchantContains: "", categoryId: "groceries", updatedAtEpochMs: 0 },
  ];

  it("reads the payee id from a payee rule and keeps manual rules out of it", () => {
    expect(payeeIdOfRule(rules[0])).toBeNull();
    expect(payeeIdOfRule(rules[1])).toBe("6f0c");
  });

  it("prefers the payee's rule over its default category", () => {
    const zomato = payee({ id: "6f0c", defaultCategoryId: "dining" });
    expect(usualCategoryId(zomato, rules)).toBe("groceries");
    expect(usualCategoryId(payee({ id: "other", defaultCategoryId: "bills" }), rules)).toBe("bills");
  });

  it("requires 1..128 characters", () => {
    expect(ruleTextError("  ")).not.toBeNull();
    expect(ruleTextError("a".repeat(128))).toBeNull();
    expect(ruleTextError("a".repeat(129))).not.toBeNull();
  });
});

describe("payee edits", () => {
  it("checks UPI IDs and split input", () => {
    expect(upiIdError("zomato@icici")).toBeNull();
    expect(upiIdError("zomato")).not.toBeNull();
    expect(splitError(0, "Swiggy")).not.toBeNull();
    expect(splitError(1, "")).not.toBeNull();
    expect(splitError(1, "Swiggy")).toBeNull();
  });

  it("lists join targets without itself, deleted rows or own accounts", () => {
    const targets = joinTargets(
      [
        payee({ id: "a", displayName: "Zomato" }),
        payee({ id: "b", displayName: "Amazon" }),
        payee({ id: "c", displayName: "Old", deletedAtEpochMs: 5 }),
        payee({ id: "d", displayName: "Regalia", kind: "OWN_ACCOUNT" }),
      ],
      "a",
    );
    expect(targets.map((row) => row.id)).toEqual(["b"]);
    expect(isEditablePayee({ kind: "OWN_ACCOUNT" })).toBe(false);
  });

  it("counts real spends for one payee and ignores duplicates", () => {
    const stats = payeeStats(
      [
        tx({ id: "1", counterpartyId: "p", amountMinor: 10_000 }),
        tx({ id: "2", counterpartyId: "p", amountMinor: 5_000, occurredAtEpochMs: NOV_10 }),
        tx({ id: "3", counterpartyId: "p", amountMinor: 9_000, isPossibleDuplicate: true }),
        tx({ id: "4", counterpartyId: "q", amountMinor: 7_000 }),
      ],
      "p",
      NOW,
    );
    expect(stats).toEqual({ spendCount: 2, monthSpendCount: 1, totalMinor: 15_000, lastAtEpochMs: DEC_10 });
  });
});
