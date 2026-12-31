import { describe, expect, it } from "vitest";
import type { CsvImportResult } from "../api/parity/data";
import { MAX_CSV_IMPORT_BYTES } from "../api/parity/data";
import type { SyncStatement } from "../api/types";
import type { DueTimelineGroup, DueTimelineItem } from "../analytics/dueTimeline";
import { csvDataRowCount, importSizeError, importTotals, upcomingBills } from "./settingsLogic";

function item(id: string, outstandingMinor: number): DueTimelineItem {
  const statement: SyncStatement = {
    id,
    accountId: "acc-1",
    totalDueMinor: outstandingMinor,
    minimumDueMinor: null,
    dueDateEpochMs: 0,
    statementDateEpochMs: null,
    paidMinor: 0,
    status: "UNPAID",
    updatedAtEpochMs: 0,
    deletedAtEpochMs: null,
  };
  return { statement, account: null, group: "later", outstandingMinor };
}

describe("csvDataRowCount", () => {
  it("counts records after the header, ignoring blank trailing lines", () => {
    expect(csvDataRowCount("id,amount\r\n1,10\r\n2,20\r\n\r\n")).toBe(2);
  });

  it("is zero for a header-only or empty file", () => {
    expect(csvDataRowCount("id,amount\n")).toBe(0);
    expect(csvDataRowCount("")).toBe(0);
  });
});

describe("importSizeError", () => {
  it("accepts files at the phone limit and rejects anything larger", () => {
    expect(importSizeError(MAX_CSV_IMPORT_BYTES)).toBeNull();
    expect(importSizeError(MAX_CSV_IMPORT_BYTES + 1)).toMatch(/10 MB/);
  });
});

describe("importTotals", () => {
  it("adds transactions and unmatched alerts into the two result counts", () => {
    const result: CsvImportResult = {
      insertedTransactions: 3,
      skippedTransactions: 2,
      insertedUnmatchedAlerts: 1,
      skippedUnmatchedAlerts: 4,
    };
    expect(importTotals(result)).toEqual({ added: 4, alreadyHere: 6 });
  });
});

describe("upcomingBills", () => {
  it("skips paid groups and zero balances, keeps timeline order, and caps the list", () => {
    const groups: DueTimelineGroup[] = [
      { id: "overdue", label: "Overdue", items: [item("a", 500)] },
      { id: "due_soon", label: "Due soon", items: [item("b", 0), item("c", 900)] },
      { id: "later", label: "Later", items: [item("d", 700)] },
      { id: "paid", label: "Paid", items: [item("e", 300)] },
    ];
    expect(upcomingBills(groups, 10).map((row) => row.statement.id)).toEqual(["a", "c", "d"]);
    expect(upcomingBills(groups, 2).map((row) => row.statement.id)).toEqual(["a", "c"]);
  });
});
