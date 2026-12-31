import { describe, expect, it } from "vitest";
import type { InboxItem } from "../api/parity/inbox";
import {
  bulkPlan,
  categoryChoices,
  countByFilter,
  epochToIstInputs,
  filterItems,
  highlightSegments,
  inWindow,
  istInputsToEpochMs,
  merchantHistory,
  teachSpans,
} from "./inboxLogic";

function item(overrides: Partial<InboxItem>): InboxItem {
  return {
    alertId: "a1",
    transactionId: "t1",
    sourcePackage: "sample.bank",
    title: "Sample",
    text: "Synthetic text",
    postedAtEpochMs: 0,
    occurredAtEpochMs: Date.UTC(2026, 11, 30, 6, 50),
    updatedAtEpochMs: 10,
    sourceBankCode: "AXIS",
    type: "DEBIT",
    amountMinor: 34000,
    currencyCode: "INR",
    channel: "UPI",
    instrumentType: "CARD",
    instrumentLastDigits: "3391",
    merchantName: "Sample Coffee",
    reference: null,
    confidence: 0.9,
    confidenceBand: "HIGH",
    parseReasons: [],
    needsNameConfirmation: false,
    isPossibleDuplicate: false,
    duplicateOfId: null,
    duplicateOfMerchant: null,
    duplicateOfAmountMinor: null,
    duplicateOfOccurredAtEpochMs: null,
    isDuplicateOfReviewed: false,
    categoryId: null,
    suggestedCategoryId: "dining",
    accountId: "acc-1",
    accountDisplayName: "Sample Card",
    transferCounterpartyAccountId: null,
    isProposedTransfer: false,
    isTransfer: false,
    isTimeUnknown: false,
    tags: [],
    note: null,
    counterpartyId: null,
    payeeVpa: null,
    payerVpa: null,
    utr: null,
    rrn: null,
    payeeAccountMask: null,
    payerAccountMask: null,
    referenceKind: null,
    creditLimitAccountId: null,
    needsAccountChoice: false,
    ...overrides,
  };
}

const NOW: number = Date.UTC(2026, 11, 30, 13, 12);

describe("inbox filters", () => {
  it("splits ready and not sure by confidence band and counts unreadable separately", () => {
    const items: InboxItem[] = [
      item({ transactionId: "h", confidenceBand: "HIGH" }),
      item({ transactionId: "m", confidenceBand: "MEDIUM" }),
      item({ transactionId: "n", confidenceBand: null }),
    ];
    expect(countByFilter(items, 2)).toEqual({ all: 3, ready: 1, unsure: 2, teach: 2 });
    const opts = { accountId: "", window: "all" as const, now: NOW };
    expect(filterItems(items, { ...opts, filter: "ready" }).map((row) => row.transactionId)).toEqual(["h"]);
    expect(filterItems(items, { ...opts, filter: "unsure" }).map((row) => row.transactionId)).toEqual(["m", "n"]);
    expect(filterItems(items, { ...opts, filter: "teach" })).toEqual([]);
  });

  it("filters by account and IST date windows", () => {
    const items: InboxItem[] = [
      item({ transactionId: "today", occurredAtEpochMs: Date.UTC(2026, 11, 30, 6, 0) }),
      item({ transactionId: "old", occurredAtEpochMs: Date.UTC(2026, 11, 20, 6, 0), accountId: "acc-2" }),
    ];
    const base = { filter: "all" as const, now: NOW };
    expect(filterItems(items, { ...base, accountId: "acc-2", window: "all" }).map((row) => row.transactionId)).toEqual(["old"]);
    expect(filterItems(items, { ...base, accountId: "", window: "today" }).map((row) => row.transactionId)).toEqual(["today"]);
    expect(filterItems(items, { ...base, accountId: "", window: "week" }).map((row) => row.transactionId)).toEqual(["today"]);
    expect(filterItems(items, { ...base, accountId: "", window: "month" })).toHaveLength(2);
  });

  it("uses the IST day, not UTC, for today", () => {
    // IST midnight 30 Dec is 18:30 UTC on 29 Dec.
    expect(inWindow(Date.UTC(2026, 11, 29, 18, 40), "today", NOW)).toBe(true);
    expect(inWindow(Date.UTC(2026, 11, 29, 18, 10), "today", NOW)).toBe(false);
  });
});

describe("bulk approve plan", () => {
  it("skips own-account moves and possible duplicates, and reports rows that need an account", () => {
    const plan = bulkPlan([
      item({ transactionId: "ok" }),
      item({ transactionId: "move", isTransfer: true }),
      item({ transactionId: "dup", isPossibleDuplicate: true }),
      item({ transactionId: "who", needsAccountChoice: true }),
    ]);
    expect(plan.approvable.map((row) => row.transactionId)).toEqual(["ok"]);
    expect(plan).toMatchObject({ skippedTransfers: 1, skippedDuplicates: 1, skippedNoAccount: 1 });
  });
});

describe("category choices", () => {
  it("puts the suggestion first, then usage, then the rest, without duplicates or unknown ids", () => {
    expect(
      categoryChoices(["shopping", "dining", "ghost"], ["dining", "groceries", "shopping"], "groceries"),
    ).toEqual(["groceries", "shopping", "dining"]);
  });
});

describe("message highlights", () => {
  it("marks payee, digits and amount without changing the text", () => {
    const segments = highlightSegments("Spent Rs 340.00 at Sample Coffee on card ending 3391.", [
      "Sample Coffee",
      "3391",
      "340.00",
    ]);
    expect(segments.filter((segment) => segment.hit).map((segment) => segment.text)).toEqual([
      "340.00",
      "Sample Coffee",
      "3391",
    ]);
    expect(segments.map((segment) => segment.text).join("")).toBe("Spent Rs 340.00 at Sample Coffee on card ending 3391.");
  });

  it("escapes regex characters in terms", () => {
    expect(highlightSegments("A (B) C", ["(B)"]).filter((segment) => segment.hit)).toEqual([{ text: "(B)", hit: true }]);
  });
});

describe("IST time inputs", () => {
  it("reads a wall-clock time as IST regardless of the browser zone", () => {
    expect(istInputsToEpochMs("2026-12-30", "18:42")).toBe(Date.UTC(2026, 11, 30, 13, 12));
    expect(epochToIstInputs(Date.UTC(2026, 11, 30, 13, 12))).toEqual({ date: "2026-12-30", time: "18:42" });
    expect(istInputsToEpochMs("30/12/2026", "18:42")).toBeNull();
  });
});

describe("teach spans", () => {
  const tokens = [
    { start: 0, end: 3 },
    { start: 4, end: 8 },
    { start: 9, end: 12 },
  ];

  it("requires an amount and a direction, and returns spans in slot order", () => {
    expect(teachSpans({ DIRECTION: 1 }, tokens)).toEqual({
      spans: [{ start: 4, end: 8, slot: "DIRECTION" }],
      missing: ["AMOUNT"],
    });
    expect(teachSpans({ AMOUNT: 2, DIRECTION: 1 }, tokens)).toEqual({
      spans: [
        { start: 9, end: 12, slot: "AMOUNT" },
        { start: 4, end: 8, slot: "DIRECTION" },
      ],
      missing: [],
    });
  });
});

describe("merchant history", () => {
  it("counts live rows with the same payee and category", () => {
    const rows = [
      { merchantName: "Sample Coffee", categoryId: "dining", deletedAtEpochMs: null },
      { merchantName: " sample coffee ", categoryId: "dining", deletedAtEpochMs: null },
      { merchantName: "Sample Coffee", categoryId: "dining", deletedAtEpochMs: 5 },
      { merchantName: "Sample Coffee", categoryId: "shopping", deletedAtEpochMs: null },
    ];
    expect(merchantHistory(rows, "Sample Coffee", "dining")).toBe(2);
    expect(merchantHistory(rows, "Sample Coffee", null)).toBe(0);
  });
});
