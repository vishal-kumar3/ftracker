import { afterEach, describe, expect, it, vi } from "vitest";
import type { SyncTransaction } from "../api/types";
import { shortcutBlocked } from "../components/spends/keyboard";
import { groupByDay } from "./spendGroups";
import { istDateKey, istDayLabel, istEpochMs, istTimeKey, shiftMonthKey } from "./istTime";
import { kindOf, kindOptionsFor, kindPlan, withKind } from "./kindOfMoney";

function tx(partial: Partial<SyncTransaction> & Pick<SyncTransaction, "id">): SyncTransaction {
  return {
    sourceBankCode: "HDFC",
    type: "DEBIT",
    amountMinor: 10000,
    currencyCode: "INR",
    channel: "UPI",
    instrumentType: "CARD",
    instrumentLastDigits: null,
    merchantName: "Synthetic Merchant",
    reference: null,
    availableBalanceMinor: null,
    occurredAtEpochMs: istEpochMs("2026-12-30", "13:10"),
    createdAtEpochMs: 1,
    updatedAtEpochMs: 1,
    deletedAtEpochMs: null,
    categoryId: "dining",
    accountId: null,
    transferCounterpartyAccountId: null,
    tags: [],
    ...partial,
  } as SyncTransaction;
}

describe("IST day helpers", () => {
  it("uses the IST calendar day around midnight", () => {
    const justBeforeIstMidnight: number = istEpochMs("2026-12-30", "23:59");
    expect(istDateKey(justBeforeIstMidnight)).toBe("2026-12-30");
    expect(istDateKey(justBeforeIstMidnight + 60_000)).toBe("2026-12-31");
    expect(istTimeKey(istEpochMs("2026-12-30", "01:05"))).toBe("01:05");
  });

  it("labels today and earlier days", () => {
    const now: number = istEpochMs("2026-12-30", "18:42");
    expect(istDayLabel(now, now)).toBe("Today, Wednesday 30 December");
    expect(istDayLabel(istEpochMs("2026-12-29", "09:40"), now)).toBe("Tuesday 29 December");
  });

  it("wraps month keys across a year", () => {
    expect(shiftMonthKey("2027-01", -1)).toBe("2026-12");
    expect(shiftMonthKey("2026-12", 2)).toBe("2027-02");
  });
});

describe("groupByDay", () => {
  it("groups newest-first rows by IST day with a net day total", () => {
    const now: number = istEpochMs("2026-12-30", "18:42");
    const groups = groupByDay(
      [
        tx({ id: "a", occurredAtEpochMs: istEpochMs("2026-12-27", "23:30"), amountMinor: 187900 }),
        tx({ id: "b", occurredAtEpochMs: istEpochMs("2026-12-27", "10:00"), type: "CREDIT", amountMinor: 89900, tags: ["refund"] }),
        tx({ id: "c", occurredAtEpochMs: istEpochMs("2026-12-26", "08:00"), amountMinor: 1000 }),
      ],
      now,
    );
    expect(groups.map((g) => g.key)).toEqual(["2026-12-27", "2026-12-26"]);
    expect(groups[0].netMinor).toBe(98000);
    expect(groups[0].rows.map((r) => r.id)).toEqual(["a", "b"]);
  });
});

describe("money kind tags", () => {
  it("reads the kind with the phone's precedence", () => {
    expect(kindOf({ type: "DEBIT", tags: ["one_off", "own_transfer"] })).toBe("own_transfer");
    expect(kindOf({ type: "DEBIT", tags: ["repayment"] })).toBe("bill_payment");
    expect(kindOf({ type: "DEBIT", tags: ["statement_only"] })).toBe("everyday");
    expect(kindOf({ type: "CREDIT", tags: [] })).toBe("income");
  });

  it("replaces other kind tags and keeps the rest", () => {
    expect(withKind(["one_off", "statement_only", "repayment"], "investment")).toEqual(["statement_only", "investment"]);
    expect(withKind(["one_off", "auto_filed"], "everyday")).toEqual(["auto_filed"]);
  });

  it("offers debit kinds for debits and credit kinds for credits", () => {
    expect(kindOptionsFor("DEBIT").map((o) => o.value)).toContain("bill_payment");
    expect(kindOptionsFor("CREDIT").map((o) => o.value)).toContain("split_payback");
    expect(kindOptionsFor("CREDIT").map((o) => o.value)).not.toContain("one_off");
  });

  it("a bulk debit kind leaves refunds in a mixed selection alone", () => {
    const rows: SyncTransaction[] = [
      tx({ id: "debit" }),
      tx({ id: "refund", type: "CREDIT", tags: ["refund"] }),
    ];
    expect(kindPlan(rows, "everyday")).toEqual([{ id: "debit", tags: [] }]);
    expect(kindPlan(rows, "cashback")).toEqual([{ id: "refund", tags: ["cashback"] }]);
  });
});

describe("page shortcuts", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("are ignored while a modal panel or dialog is open", () => {
    let modal: object | null = null;
    vi.stubGlobal("HTMLElement", class {});
    vi.stubGlobal("document", { querySelector: () => modal });
    const event = { key: "Backspace", target: null } as unknown as KeyboardEvent;
    expect(shortcutBlocked(event)).toBe(false);
    modal = {};
    expect(shortcutBlocked(event)).toBe(true);
  });
});
