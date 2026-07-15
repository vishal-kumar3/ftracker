import { describe, expect, it } from "vitest";
import type { SyncAccount, SyncStatement } from "../api/types";
import {
  buildDueTimeline,
  classifyDueGroup,
  countNeedsAttentionDues,
  DUE_SOON_WINDOW_MS,
} from "./dueTimeline";

const NOW: number = Date.parse("2026-07-16T12:00:00Z");

function statement(partial: Partial<SyncStatement> & Pick<SyncStatement, "id" | "dueDateEpochMs" | "status">): SyncStatement {
  return {
    accountId: "acc-1",
    totalDueMinor: 10_000,
    minimumDueMinor: 1_000,
    statementDateEpochMs: null,
    paidMinor: 0,
    updatedAtEpochMs: NOW,
    deletedAtEpochMs: null,
    ...partial,
  };
}

const account: SyncAccount = {
  id: "acc-1",
  displayName: "HDFC Millennia",
  kind: "CREDIT_CARD",
  bankCode: "HDFC",
  lastDigits: "1234",
  currencyCode: "INR",
  creditLimitMinor: 100_000_00,
  rewardBaseBps: null,
  rewardCategoryJson: null,
  colorHex: null,
  isArchived: false,
  isApproved: true,
  updatedAtEpochMs: NOW,
  deletedAtEpochMs: null,
};

describe("classifyDueGroup", () => {
  it("classifies paid by status even if due date is in the past", () => {
    expect(classifyDueGroup("PAID", NOW - 86_400_000, NOW)).toBe("paid");
  });

  it("classifies overdue by status or past due date", () => {
    expect(classifyDueGroup("OVERDUE", NOW + 86_400_000, NOW)).toBe("overdue");
    expect(classifyDueGroup("OPEN", NOW - 1, NOW)).toBe("overdue");
  });

  it("classifies due soon within the 7-day window", () => {
    expect(classifyDueGroup("OPEN", NOW + DUE_SOON_WINDOW_MS, NOW)).toBe("due_soon");
    expect(classifyDueGroup("PARTIAL", NOW + 86_400_000, NOW)).toBe("due_soon");
  });

  it("classifies later beyond the window", () => {
    expect(classifyDueGroup("OPEN", NOW + DUE_SOON_WINDOW_MS + 1, NOW)).toBe("later");
  });
});

describe("buildDueTimeline", () => {
  it("groups and sorts by due date, skipping deleted statements", () => {
    const groups = buildDueTimeline(
      [
        statement({ id: "later", dueDateEpochMs: NOW + DUE_SOON_WINDOW_MS + 10_000, status: "OPEN" }),
        statement({ id: "soon-b", dueDateEpochMs: NOW + 2 * 86_400_000, status: "OPEN" }),
        statement({ id: "soon-a", dueDateEpochMs: NOW + 86_400_000, status: "PARTIAL" }),
        statement({ id: "over", dueDateEpochMs: NOW - 86_400_000, status: "OPEN" }),
        statement({ id: "paid", dueDateEpochMs: NOW - 10, status: "PAID", paidMinor: 10_000 }),
        statement({
          id: "gone",
          dueDateEpochMs: NOW,
          status: "OPEN",
          deletedAtEpochMs: NOW,
        }),
      ],
      [account],
      NOW
    );
    expect(groups.map((group) => group.id)).toEqual(["overdue", "due_soon", "later", "paid"]);
    expect(groups[0]?.items.map((item) => item.statement.id)).toEqual(["over"]);
    expect(groups[1]?.items.map((item) => item.statement.id)).toEqual(["soon-a", "soon-b"]);
    expect(groups[2]?.items.map((item) => item.statement.id)).toEqual(["later"]);
    expect(groups[3]?.items[0]?.outstandingMinor).toBe(0);
    expect(countNeedsAttentionDues(groups)).toBe(3);
  });
});
