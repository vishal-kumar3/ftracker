import { render } from "svelte/server";
import { describe, expect, it } from "vitest";
import ComparePanel from "../components/month/ComparePanel.svelte";
import fixture from "./spendComparison.fixture.json";
import type { SyncAccount, SyncStatement, SyncTransaction } from "../api/types";
import { istDayStartMs } from "./aggregates";
import { notRecurringTarget, pickInsights } from "./insightStrip";
import {
  applyMoneyKindCorrection,
  applyMoneyKinds,
  computeBridge,
  isOneOff,
  medianDebitMinor,
} from "./spendBridge";
import { computeBreakdown } from "./spendComparison";
import { cardCycleRows, cardsWithoutStatementDay, statementDayOf } from "./cardCycles";
import {
  comparisonLabel,
  DEFAULT_SPEND_CHOICE,
  effectiveSpendChoice,
  nextIdsAfterToggle,
  ofIds,
  parseStoredSpendChoice,
  periodLabel,
  resolveSpendChoice,
  sanitizeSpendChoice,
  scopeRows,
  withScope,
  type SpendChoice,
} from "./spendChoice";
import {
  calendarMonth,
  cardCycle,
  compareSpend,
  comparisonHeadlineLabel,
  customRange,
  cycleContaining,
  dayCount,
  lastNEquivalentPeriods,
  previousEquivalent,
  rollingWindow,
  samePeriodLastYear,
  type SpendBreakdown,
} from "./spendComparison";

const rows: SyncTransaction[] = fixture.rows as SyncTransaction[];

const BASE_ACCOUNT = {
  displayName: "AXIS ••••1234",
  bankCode: "AXIS",
  lastDigits: "1234",
  currencyCode: "INR",
  creditLimitMinor: 10000000,
  rewardBaseBps: null,
  rewardCategoryJson: null,
  colorHex: null,
  isArchived: false,
  isApproved: true,
  updatedAtEpochMs: 1,
  deletedAtEpochMs: null,
};
const accounts: SyncAccount[] = fixture.accounts.map((a) => ({ ...BASE_ACCOUNT, ...a })) as SyncAccount[];
const statements: SyncStatement[] = fixture.statements.map((s) => ({
  totalDueMinor: 100000,
  minimumDueMinor: null,
  dueDateEpochMs: s.statementDateEpochMs,
  paidMinor: 0,
  status: "OPEN",
  updatedAtEpochMs: 1,
  ...s,
})) as SyncStatement[];

const strip = (b: SpendBreakdown) => ({
  gross: b.grossMinor,
  refund: b.refundMinor,
  cashback: b.cashbackMinor,
  net: b.netMinor,
});

// The Kotlin SpendComparisonParityTest reads this same fixture, so phone and web agree by construction.
describe("phone/web comparison parity (shared fixture, runs under any TZ)", () => {
  it("has every scenario the Kotlin parity test counts", () => {
    expect(fixture.scenarios).toHaveLength(28);
  });

  for (const scenario of fixture.scenarios) {
    it(scenario.name, () => {
      const eff = effectiveSpendChoice(parseStoredSpendChoice(JSON.stringify(scenario.choice)), accounts, statements);
      const { period, basis } = resolveSpendChoice(eff.choice, scenario.nowEpochMs, eff.statementDay);
      const r = compareSpend(
        scopeRows(rows, eff.choice.scope),
        period,
        basis,
        scenario.nowEpochMs,
        eff.choice.sameDayToDate
      );
      const e = scenario.expected;
      expect(strip(r.current)).toEqual(e.current);
      expect(strip(r.comparison)).toEqual(e.comparison);
      expect(r.deltaMinor).toBe(e.deltaMinor);
      expect(r.currentDays).toBe(e.currentDays);
      expect(r.comparisonDays).toBe(e.comparisonDays);
      expect(r.currentPerDayMinor).toBe(e.currentPerDayMinor);
      expect(r.comparisonPerDayMinor).toBe(e.comparisonPerDayMinor);
      expect(r.isClamped).toBe(e.isClamped);
      expect(r.showPerDay).toBe(e.showPerDay);
      expect(r.topCategoryCauses.map((c) => ({ key: c.key, deltaMinor: c.deltaMinor }))).toEqual(
        e.topCategory
      );
      expect(r.topMerchantCauses.map((c) => ({ key: c.key, deltaMinor: c.deltaMinor }))).toEqual(
        e.topMerchant
      );
    });
  }

  it("March 31 against February clamps and says so (hand-checked figures)", () => {
    const s = fixture.scenarios.find((x) => x.name.startsWith("open March 31"))!;
    expect(s.expected).toMatchObject({
      deltaMinor: 41000,
      currentDays: 31,
      comparisonDays: 28,
      isClamped: true,
      showPerDay: true,
    });
  });

  it("edge scenarios keep their hand-checked shape", () => {
    const by = (n: string) => fixture.scenarios.find((x) => x.name === n)!.expected;
    expect(by("net floored at zero").current).toMatchObject({ gross: 10000, refund: 50000, net: 0 });
    expect(by("repayment-tagged debit excluded").current.gross).toBe(0);
    expect(by("custom period starting in the future")).toMatchObject({ currentDays: 0, currentPerDayMinor: 0 });
    expect(by("exact zero delta")).toMatchObject({ deltaMinor: 0, topCategory: [], topMerchant: [] });
    expect(by("empty comparison period").comparison.net).toBe(0);
  });

  it("puts 23:30 IST on the old month and 00:30 IST on the new one", () => {
    const now = Date.parse("2026-12-05T12:00:00+05:30");
    const nov = compareSpend(rows, calendarMonth(2026, 11), { kind: "single", period: calendarMonth(2026, 10) }, now);
    expect(nov.current.byMerchant.get("early bird cafe")).toBe(44400);
    expect(nov.current.byMerchant.has("late night cafe")).toBe(false);
    expect(nov.comparison.byMerchant.get("late night cafe")).toBe(77700);
  });
});

describe("period model", () => {
  it("mirrors the phone's previous / last-year rules", () => {
    expect(previousEquivalent(calendarMonth(2027, 1))).toEqual(calendarMonth(2026, 12));
    expect(samePeriodLastYear(calendarMonth(2026, 2))).toEqual(calendarMonth(2025, 2));
    expect(previousEquivalent(customRange("2026-10-01", "2026-10-21"))).toEqual(
      customRange("2026-09-11", "2026-10-01")
    );
    expect(previousEquivalent(rollingWindow(30, "2026-11-16"))).toEqual(
      rollingWindow(30, "2026-10-17")
    );
    // Leap day clamps like java.time minusYears.
    expect(samePeriodLastYear(customRange("2028-02-29", "2028-03-05"))).toEqual(
      customRange("2027-02-28", "2027-03-05")
    );
    expect(() => customRange("2026-10-01", "2026-10-01")).toThrow();
  });

  it("maps inclusive UI dates to a half-open range", () => {
    const { period } = resolveSpendChoice(
      { ...DEFAULT_SPEND_CHOICE, period: { kind: "custom", start: "2026-10-01", end: "2026-10-20" } },
      Date.parse("2026-11-15T12:00:00+05:30")
    );
    expect(period).toEqual(customRange("2026-10-01", "2026-10-21"));
  });

  it("labels like the phone", () => {
    const now = Date.parse("2026-11-15T12:00:00+05:30");
    const { period, basis } = resolveSpendChoice(
      { ...DEFAULT_SPEND_CHOICE, comparison: { kind: "last_year" } },
      now
    );
    expect(periodLabel(period, now)).toBe("November");
    expect(comparisonLabel(basis, now)).toBe("November 2025");
    expect(periodLabel(rollingWindow(30, "2026-11-16"), now)).toBe("Last 30 days");
    expect(
      comparisonLabel(resolveSpendChoice({ ...DEFAULT_SPEND_CHOICE, comparison: { kind: "average_3" } }, now).basis, now)
    ).toBe("the average of the last 3 months");
  });
});

describe("stored choice", () => {
  it("defaults when missing, unknown, or invalid", () => {
    expect(parseStoredSpendChoice(null)).toEqual(DEFAULT_SPEND_CHOICE);
    expect(parseStoredSpendChoice("{nope")).toEqual(DEFAULT_SPEND_CHOICE);
    expect(
      parseStoredSpendChoice(
        JSON.stringify({ period: { kind: "custom", start: "2026-10-09", end: "2026-10-01" }, comparison: { kind: "x" } })
      )
    ).toEqual(DEFAULT_SPEND_CHOICE);
  });

  it("rejects impossible calendar dates instead of rolling them over", () => {
    for (const [start, end] of [["2026-02-31", "2026-03-05"], ["2026-03-01", "2026-04-31"]]) {
      expect(
        parseStoredSpendChoice(JSON.stringify({ period: { kind: "custom", start, end }, comparison: { kind: "previous" } }))
      ).toEqual(DEFAULT_SPEND_CHOICE);
    }
  });

  it("round-trips a saved choice", () => {
    const saved: SpendChoice = {
      scope: { kind: "combined" },
      period: { kind: "custom", start: "2026-10-01", end: "2026-10-20" },
      comparison: { kind: "average_3" },
      sameDayToDate: false,
      hideInvestments: true,
    };
    expect(parseStoredSpendChoice(JSON.stringify(saved))).toEqual(saved);
  });

  it("keeps one-account scope when the last selected id is unchecked", () => {
    expect(nextIdsAfterToggle(["acct-c"], "acct-c", false)).toEqual(["acct-c"]);
    expect(ofIds(nextIdsAfterToggle(["acct-c"], "acct-c", false))).toEqual({ kind: "account", accountId: "acct-c" });
    expect(nextIdsAfterToggle(["acct-c"], "acct-m", true)).toEqual(["acct-c", "acct-m"]);
    expect(ofIds(nextIdsAfterToggle(["acct-c"], "acct-m", true))).toEqual({
      kind: "selected",
      accountIds: ["acct-c", "acct-m"],
    });
    expect(nextIdsAfterToggle([], "acct-c", true)).toEqual(["acct-c"]);
    expect(nextIdsAfterToggle(["acct-c", "acct-m"], "acct-m", false)).toEqual(["acct-c"]);
  });

  it("ticks the account of a one-account scope so no stale box survives a scope change", () => {
    const { body } = render(ComparePanel, {
      props: {
        accounts,
        statements,
        choice: { ...DEFAULT_SPEND_CHOICE, scope: { kind: "account", accountId: accounts[0].id } },
        nowMs: istDayStartMs(2026, 9, 20),
        onchange: () => {},
        onclose: () => {},
      },
    });
    const scopeChips: string = body.slice(body.indexOf('id="accounts-label"'), body.indexOf('id="period-label"'));
    expect(scopeChips.match(/aria-pressed="true"/g)).toHaveLength(1);
  });
});

describe("comparisonHeadlineLabel", () => {
  const single = (p: ReturnType<typeof calendarMonth>) => ({ kind: "single" as const, period: p });
  it("names the same days only when the comparison was partial", () => {
    expect(comparisonHeadlineLabel(single(calendarMonth(2026, 10)), 15, "October")).toBe(
      "the same days of October"
    );
    // 31 Mar vs February clamp: all 28 February days counted.
    expect(comparisonHeadlineLabel(single(calendarMonth(2026, 2)), 28, "February")).toBe("February");
    expect(comparisonHeadlineLabel(single(calendarMonth(2026, 10)), 31, "October")).toBe("October");
  });
});

describe("card cycles", () => {
  it("closes on the statement day: day 4 runs 5th to 4th", () => {
    const c = cycleContaining(4, "2026-04-02");
    expect([c.startDate, c.endDateExclusive, dayCount(c)]).toEqual(["2026-03-05", "2026-04-05", 31]);
    expect(cycleContaining(4, "2026-04-04")).toEqual(cardCycle(4, 2026, 4));
    expect(cycleContaining(4, "2026-04-05")).toEqual(cardCycle(4, 2026, 5));
  });

  it("day 5 across February is 28 days", () => {
    const c = cardCycle(5, 2026, 3);
    expect([c.startDate, c.endDateExclusive, dayCount(c)]).toEqual(["2026-02-06", "2026-03-06", 28]);
  });

  it("day 31 clamps to month end (February, April) and 31 Mar steps back to February", () => {
    const feb = cardCycle(31, 2026, 2);
    expect([feb.startDate, feb.endDateExclusive]).toEqual(["2026-02-01", "2026-03-01"]);
    const apr = cardCycle(31, 2026, 4);
    expect([apr.startDate, apr.endDateExclusive]).toEqual(["2026-04-01", "2026-05-01"]);
    expect(previousEquivalent(cardCycle(31, 2026, 3))).toEqual(feb);
    expect(cycleContaining(31, "2026-02-28")).toEqual(feb);
    expect(cycleContaining(31, "2026-03-01")).toEqual(cardCycle(31, 2026, 3));
  });

  it("day 30 leaves no gap or overlap around February", () => {
    const feb = cardCycle(30, 2026, 2);
    const mar = cardCycle(30, 2026, 3);
    expect(feb.startDate).toBe("2026-01-31");
    expect(feb.endDateExclusive).toBe(mar.startDate);
    expect(mar.endDateExclusive).toBe("2026-03-31");
  });

  it("same period last year from a 29 Feb close", () => {
    const leap = cardCycle(29, 2028, 2);
    expect([leap.startDate, leap.endDateExclusive]).toEqual(["2028-01-30", "2028-03-01"]);
    const last = samePeriodLastYear(leap);
    expect(last).toEqual(cardCycle(29, 2027, 2));
    expect([last.startDate, last.endDateExclusive]).toEqual(["2027-01-30", "2027-03-01"]);
  });

  it("average of 3 uses the 3 previous cycles, nearest first", () => {
    expect(lastNEquivalentPeriods(cardCycle(4, 2026, 4), 3)).toEqual([
      cardCycle(4, 2026, 3),
      cardCycle(4, 2026, 2),
      cardCycle(4, 2026, 1),
    ]);
  });

  it("statement day: user-set wins, then latest live statement, else unknown", () => {
    const byId = (id: string) => accounts.find((a) => a.id === id)!;
    expect(statementDayOf(byId("acct-c"), statements)).toBe(4);
    expect(statementDayOf(byId("acct-m"), statements)).toBe(31);
    expect(statementDayOf(byId("acct-x"), statements)).toBeNull();
    expect(statementDayOf({ ...byId("acct-c"), kind: "BANK" }, statements)).toBeNull();
  });

  it("cycle strip shows only cards with a known day; the rest get a nudge", () => {
    const now = Date.parse("2030-04-02T12:00:00+05:30");
    const strip = cardCycleRows(accounts, statements, rows, now);
    expect(strip.map((r) => r.account.id)).toEqual(["acct-c", "acct-m"]);
    expect(strip[0]).toMatchObject({ spendMinor: 352000, daysLeft: 3 });
    expect(strip[0].lastStatement?.id).toBe("st-c");
    expect(cardsWithoutStatementDay(accounts, statements).map((a) => a.id)).toEqual(["acct-x"]);
  });

  it("sanitizes stored choices and picks a default period per scope", () => {
    const cycleChoice: SpendChoice = {
      ...DEFAULT_SPEND_CHOICE,
      scope: { kind: "account", accountId: "gone" },
      period: { kind: "this_cycle" },
    };
    expect(sanitizeSpendChoice(cycleChoice, false, null)).toEqual(DEFAULT_SPEND_CHOICE);
    expect(sanitizeSpendChoice({ ...DEFAULT_SPEND_CHOICE, period: { kind: "this_cycle" } }, false, 4).period).toEqual({
      kind: "this_month",
    });
    expect(
      sanitizeSpendChoice({ ...cycleChoice, scope: { kind: "account", accountId: "acct-x" } }, true, null).period
    ).toEqual({ kind: "this_month" });
    expect(withScope(DEFAULT_SPEND_CHOICE, { kind: "account", accountId: "acct-c" }, 4).period).toEqual({
      kind: "this_cycle",
    });
    expect(withScope(DEFAULT_SPEND_CHOICE, { kind: "account", accountId: "acct-b" }, null).period).toEqual({
      kind: "this_month",
    });
  });

  it("falls back to combined + this month for an archived or unapproved scoped account", () => {
    const stored: SpendChoice = {
      ...DEFAULT_SPEND_CHOICE,
      scope: { kind: "account", accountId: "acct-c" },
      period: { kind: "this_cycle" },
    };
    for (const patch of [{ isArchived: true }, { isApproved: false }]) {
      const scoped: SyncAccount[] = accounts.map((a) => (a.id === "acct-c" ? { ...a, ...patch } : a));
      const eff = effectiveSpendChoice(stored, scoped, statements);
      expect(eff.choice).toEqual(DEFAULT_SPEND_CHOICE);
      expect(eff.account).toBeNull();
      expect(eff.statementDay).toBeNull();
    }
    expect(effectiveSpendChoice(stored, accounts, statements).choice).toEqual(stored);
  });

  it("stores scope and cycle period; unknown scope falls back to combined", () => {
    const saved: SpendChoice = {
      scope: { kind: "account", accountId: "acct-c" },
      period: { kind: "this_cycle" },
      comparison: { kind: "previous" },
      sameDayToDate: true,
      hideInvestments: false,
    };
    expect(parseStoredSpendChoice(JSON.stringify(saved))).toEqual(saved);
    expect(parseStoredSpendChoice(JSON.stringify({ ...saved, scope: { kind: "account", accountId: 7 } })).scope).toEqual({
      kind: "combined",
    });
  });

  it("parses a selected set, scopes those rows, and keeps the old account shape", () => {
    const parsed = parseStoredSpendChoice(
      JSON.stringify({
        scope: { kind: "selected", accountIds: ["acct-m", "acct-c", "acct-m"] },
        period: { kind: "this_cycle" },
        comparison: { kind: "previous" },
        sameDayToDate: true,
        hideInvestments: false,
      })
    );
    expect(parsed.scope).toEqual({ kind: "selected", accountIds: ["acct-c", "acct-m"] });
    expect(parseStoredSpendChoice(JSON.stringify({ scope: { kind: "account", accountId: "acct-c" } })).scope).toEqual({
      kind: "account",
      accountId: "acct-c",
    });
    const cash: SyncTransaction = { ...rows[0], id: "cash-1", accountId: null, merchantName: "SAMPLE SHOP" };
    const selectedRows = scopeRows([...rows, cash], { kind: "selected", accountIds: ["acct-c", "acct-m"] });
    expect(selectedRows.every((r) => r.accountId === "acct-c" || r.accountId === "acct-m")).toBe(true);
    expect(selectedRows.some((r) => r.id === "cash-1")).toBe(false);
    expect(scopeRows([...rows, cash], { kind: "combined" }).some((r) => r.id === "cash-1")).toBe(true);
    const now = Date.parse("2030-03-15T12:00:00+05:30");
    expect(resolveSpendChoice(parsed, now, 4).period).toEqual(calendarMonth(2030, 3));
    expect(
      sanitizeSpendChoice({ ...parsed, period: { kind: "this_cycle" } }, true, 4).period
    ).toEqual({ kind: "this_month" });
    expect(sanitizeSpendChoice({ ...parsed, period: { kind: "this_cycle" } }, true, 4).scope).toEqual(parsed.scope);
    expect(withScope(DEFAULT_SPEND_CHOICE, { kind: "selected", accountIds: ["acct-c", "acct-m"] }, 4)).toMatchObject({
      scope: { kind: "selected", accountIds: ["acct-c", "acct-m"] },
      period: { kind: "this_month" },
    });
  });

  it("drops gone selected ids and falls back when fewer than two remain", () => {
    const stored: SpendChoice = {
      ...DEFAULT_SPEND_CHOICE,
      scope: { kind: "selected", accountIds: ["acct-c", "acct-m", "gone"] },
      period: { kind: "this_cycle" },
    };
    const twoLeft = effectiveSpendChoice(stored, accounts, statements);
    expect(twoLeft.choice.scope).toEqual({ kind: "selected", accountIds: ["acct-c", "acct-m"] });
    expect(twoLeft.choice.period).toEqual({ kind: "this_month" });
    expect(twoLeft.account).toBeNull();
    expect(twoLeft.statementDay).toBeNull();
    const oneLeftAccounts: SyncAccount[] = accounts.map((a) =>
      a.id === "acct-m" ? { ...a, isApproved: false } : a
    );
    const oneLeft = effectiveSpendChoice(stored, oneLeftAccounts, statements);
    expect(oneLeft.choice.scope).toEqual({ kind: "account", accountId: "acct-c" });
    expect(oneLeft.account?.id).toBe("acct-c");
    const noneLeftAccounts: SyncAccount[] = accounts.map((a) =>
      a.id === "acct-c" || a.id === "acct-m" ? { ...a, isArchived: true } : a
    );
    const noneLeft = effectiveSpendChoice(
      { ...stored, period: { kind: "last_30" } },
      noneLeftAccounts,
      statements
    );
    expect(noneLeft.choice).toEqual(DEFAULT_SPEND_CHOICE);
    expect(noneLeft.account).toBeNull();
  });

  it("labels cycles like the phone", () => {
    const now = Date.parse("2026-04-02T12:00:00+05:30");
    expect(periodLabel(cardCycle(4, 2026, 4), now, "HDFC ••••1234")).toBe("HDFC ••••1234 cycle 5 Mar–4 Apr");
    expect(periodLabel(cardCycle(4, 2026, 4), now)).toBe("cycle 5 Mar–4 Apr");
    expect(periodLabel(calendarMonth(2026, 4), now, "HDFC ••••1234")).toBe("HDFC ••••1234 · April");
    expect(
      comparisonLabel({ kind: "average", periods: lastNEquivalentPeriods(cardCycle(4, 2026, 4), 3) }, now)
    ).toBe("the average of the last 3 cycles");
    const prev = { kind: "single" as const, period: cardCycle(4, 2026, 3) };
    expect(comparisonHeadlineLabel(prev, 20, comparisonLabel(prev, now))).toBe("the same days of cycle 5 Feb–4 Mar");
  });
});

describe("money-kind bridge (shared fixture, phone parity)", () => {
  const bridgeRows = fixture.bridge.rows as SyncTransaction[];

  it("has every scenario the Kotlin parity test counts", () => {
    expect(fixture.bridge.scenarios).toHaveLength(4);
  });

  for (const sc of fixture.bridge.scenarios) {
    it(sc.name, () => {
      const scoped = scopeRows(bridgeRows, sc.scope.kind === "account" ? { kind: "account", accountId: sc.scope.accountId! } : { kind: "combined" });
      const b = computeBridge(scoped, sc.startMs, sc.endMs, sc.hideInvestments);
      const e = sc.expected;
      expect({
        moneyOut: b.moneyOutMinor, own: b.ownTransferMinor, bill: b.billPaymentMinor, inv: b.investmentMinor,
        gross: b.grossMinor, refund: b.refundMinor, cashback: b.cashbackMinor, split: b.splitPaybackMinor,
        net: b.netMinor, oneOff: b.oneOffMinor, everyday: b.everydayMinor,
      }).toEqual({
        moneyOut: e.moneyOut, own: e.ownTransfer, bill: e.billPayment, inv: e.investment,
        gross: e.gross, refund: e.refund, cashback: e.cashback, split: e.splitPayback,
        net: e.net, oneOff: e.oneOff, everyday: e.everyday,
      });
      expect(b.investmentsHidden).toBe(sc.hideInvestments);
      // The comparison engine feeds on the same filter: same gross and net as the bridge.
      const cmp = computeBreakdown(scoped, sc.startMs, sc.endMs, sc.hideInvestments);
      expect([cmp.grossMinor, cmp.netMinor, cmp.splitPaybackMinor]).toEqual([e.gross, e.net, e.splitPayback]);
      // Each line is tappable: its rows add up to its amount.
      expect(b.rows.money_out.reduce((t, r) => t + r.amountMinor, 0)).toBe(e.moneyOut);
      expect(b.rows.everyday.length + b.rows.one_off.length).toBe(b.rows.gross.length);
    });
  }

  it("never lets an own transfer, bill payment, or hidden investment become a cause", () => {
    const cmp = computeBreakdown(bridgeRows, 0, Number.MAX_SAFE_INTEGER, true);
    expect([...cmp.byMerchant.keys()]).toEqual(["bridge mart"]);
    // Gross all-time with investments hidden: 1,700,000 in August plus 200,000 in September.
    expect([...cmp.byCategory.values()].reduce((t, v) => t + v, 0)).toBe(1900000);
  });

  it("flags a large debit automatically, and 'Not a one-off' sticks until it is tagged again", () => {
    const x17 = bridgeRows.find((r) => r.id === "x17")!;
    const median = medianDebitMinor(bridgeRows, false);
    expect(median).toBe(120000);
    expect(isOneOff(x17, median)).toBe(true);
    const unmarked = { ...x17, tags: applyMoneyKinds(x17.tags ?? [], new Set(), true) };
    expect(unmarked.tags).toEqual(["not_one_off"]);
    expect(isOneOff(unmarked, median)).toBe(false);
    const again = { ...x17, tags: applyMoneyKinds(unmarked.tags, new Set(["one_off"]), false) };
    expect(again.tags).toEqual(["one_off"]);
    expect(isOneOff(again, median)).toBe(true);
  });

  it("needs history, and a floor, before flagging", () => {
    expect(medianDebitMinor(bridgeRows.slice(4, 8), false)).toBeNull();
    const small = { ...bridgeRows[0], tags: [], amountMinor: 499999 };
    expect(isOneOff(small, 100)).toBe(false);
  });

  it("applyMoneyKinds keeps other tags and puts money kinds first", () => {
    expect(applyMoneyKinds(["refund", "own_transfer", "food"], new Set(["investment"]), false)).toEqual([
      "investment", "refund", "food",
    ]);
  });

  it("applyMoneyKinds keeps money kinds when the row already has 8 tags", () => {
    const full = ["t1", "t2", "t3", "t4", "t5", "t6", "t7", "t8"];
    expect(applyMoneyKinds(full, new Set(["investment"]), false)).toEqual([
      "investment", "t1", "t2", "t3", "t4", "t5", "t6", "t7",
    ]);
    expect(applyMoneyKinds(full, new Set(), true)).toEqual(["not_one_off", "t1", "t2", "t3", "t4", "t5", "t6", "t7"]);
  });

  it("a correction only touches the one-off state when that box changed", () => {
    // Auto-flagged row: ticking Investment leaves the one-off automatic.
    expect(applyMoneyKindCorrection([], new Set(["investment", "one_off"]), true, false)).toEqual(["investment"]);
    // Unticking the auto-flagged one-off stores the correction.
    expect(applyMoneyKindCorrection([], new Set(), true, true)).toEqual(["not_one_off"]);
    // An explicit one_off tag is kept when another kind changes.
    expect(applyMoneyKindCorrection(["one_off"], new Set(["investment", "one_off"]), true, false)).toEqual([
      "investment", "one_off",
    ]);
    // Saving with nothing changed on an auto-flagged row writes nothing new.
    expect(applyMoneyKindCorrection([], new Set(["one_off"]), true, false)).toEqual([]);
  });

  it("investment debits are not auto-flagged, but an explicit one_off tag still counts", () => {
    const base = bridgeRows.find((r) => r.id === "x17")!;
    expect(isOneOff({ ...base, tags: [] }, 100000)).toBe(true);
    expect(isOneOff({ ...base, tags: ["investment"] }, 100000)).toBe(false);
    expect(isOneOff({ ...base, tags: ["own_transfer"] }, 100000)).toBe(false);
    expect(isOneOff({ ...base, tags: ["investment", "one_off"] }, 100000)).toBe(true);
  });
});

describe("money-kind bridge auto-flag edges (shared fixture, phone parity)", () => {
  const bridge = fixture.bridge as unknown as {
    rows: SyncTransaction[];
    autoFlag: {
      rows: SyncTransaction[];
      scenarios: {
        name: string;
        hideInvestments: boolean;
        startMs: number;
        endMs: number;
        expected: Record<string, number> & { oneOffIds: string[] };
      }[];
    };
  };
  const rows = bridge.autoFlag.rows;

  it("has the auto-flag scenarios the Kotlin parity test counts", () => {
    expect(bridge.autoFlag.scenarios).toHaveLength(2);
    expect(medianDebitMinor(rows, false)).toBe(120000);
  });

  for (const sc of bridge.autoFlag.scenarios) {
    it(sc.name, () => {
      const b = computeBridge(scopeRows(rows, { kind: "combined" }), sc.startMs, sc.endMs, sc.hideInvestments);
      const e = sc.expected;
      expect({
        moneyOut: b.moneyOutMinor, own: b.ownTransferMinor, bill: b.billPaymentMinor, inv: b.investmentMinor,
        gross: b.grossMinor, refund: b.refundMinor, cashback: b.cashbackMinor, split: b.splitPaybackMinor,
        net: b.netMinor, oneOff: b.oneOffMinor, everyday: b.everydayMinor,
      }).toEqual({
        moneyOut: e.moneyOut, own: e.ownTransfer, bill: e.billPayment, inv: e.investment,
        gross: e.gross, refund: e.refund, cashback: e.cashback, split: e.splitPayback,
        net: e.net, oneOff: e.oneOff, everyday: e.everyday,
      });
      expect(b.rows.one_off.map((r) => r.id).sort()).toEqual([...e.oneOffIds].sort());
    });
  }
});

describe("insight strip (shared fixture, phone parity)", () => {
  const insightRows = fixture.insights.rows as SyncTransaction[];

  it("dismisses on the newest row that still has room for a tag", () => {
    const [a, b, c] = insightRows.slice(0, 3);
    const full = { ...c, tags: ["t1", "t2", "t3", "t4", "t5", "t6", "t7", "t8"] };
    expect(notRecurringTarget([a, full, b])?.id).toBe(b.id);
    expect(notRecurringTarget([full])).toBeNull();
  });

  it("has every scenario the Kotlin parity test counts", () => {
    expect(fixture.insights.scenarios).toHaveLength(16);
  });

  type InsightScenario = {
    name: string;
    nowMs: number;
    year?: number;
    month?: number;
    custom?: [string, string];
    rolling?: [number, string];
    scopeAccountId?: string;
    scopeAccountIds?: string[];
    budgets?: { categoryId: string; amountMinor: number }[];
    accounts?: SyncAccount[];
    statements?: SyncStatement[];
    /** Per-row tag overrides, e.g. a "Not recurring" dismissal. */
    tags?: Record<string, string[]>;
    /** Rows only this scenario sees (on top of the shared rows). */
    extraRows?: SyncTransaction[];
    expected: unknown[];
  };

  for (const sc of fixture.insights.scenarios as unknown as InsightScenario[]) {
    it(sc.name, () => {
      const period = sc.rolling
        ? rollingWindow(sc.rolling[0], sc.rolling[1])
        : sc.custom
          ? customRange(sc.custom[0], sc.custom[1])
          : calendarMonth(sc.year!, sc.month!);
      const selectedIds: string[] | null =
        sc.scopeAccountIds && sc.scopeAccountIds.length >= 2 ? sc.scopeAccountIds : null;
      const scopeAccountId: string | null = selectedIds === null ? (sc.scopeAccountId ?? null) : null;
      const tagged = [...insightRows, ...(sc.extraRows ?? [])].map((r) => (sc.tags?.[r.id] ? { ...r, tags: sc.tags[r.id] } : r));
      const scoped =
        selectedIds !== null
          ? tagged.filter((r) => r.accountId !== null && selectedIds.includes(r.accountId))
          : scopeAccountId === null
            ? tagged
            : tagged.filter((r) => r.accountId === scopeAccountId);
      const result = compareSpend(scoped, period, { kind: "single", period: previousEquivalent(period) }, sc.nowMs);
      const [sy, sm, sd] = period.startDate.split("-").map(Number);
      const [ey, em, ed] = period.endDateExclusive.split("-").map(Number);
      const bridge = computeBridge(scoped, istDayStartMs(sy, sm - 1, sd), istDayStartMs(ey, em - 1, ed));
      const actual = pickInsights(scoped, period, result, bridge, sc.nowMs, false, {
        budgets: sc.budgets,
        accounts: sc.accounts,
        statements: sc.statements,
        scopeAccountId,
        scopeAccountIds: selectedIds,
      }).map((i) => ({
        kind: i.kind.toUpperCase(),
        merchantKey: i.merchantKey,
        amountMinor: i.amountMinor,
        causeMinor: i.causeMinor,
        count: i.count,
        cadenceDays: i.cadenceDays,
        dateMs: i.dateMs,
        rowIds: i.rowIds,
        subjectId: i.subjectId ?? null,
        capMinor: i.capMinor ?? 0,
        isOverdue: i.isOverdue ?? false,
      }));
      expect(actual).toEqual(sc.expected);
    });
  }

  it("keeps budget pace Combined-only and filters card due to the selected ids", () => {
    const sc = (fixture.insights.scenarios as unknown as InsightScenario[]).find((s) =>
      s.name.startsWith("open May with budgets")
    )!;
    const period = calendarMonth(2031, 5);
    const tagged = insightRows;
    const result = compareSpend(tagged, period, { kind: "single", period: previousEquivalent(period) }, sc.nowMs);
    const [sy, sm, sd] = period.startDate.split("-").map(Number);
    const [ey, em, ed] = period.endDateExclusive.split("-").map(Number);
    const bridge = computeBridge(tagged, istDayStartMs(sy, sm - 1, sd), istDayStartMs(ey, em - 1, ed));
    const combined = pickInsights(tagged, period, result, bridge, sc.nowMs, false, {
      budgets: sc.budgets,
      accounts: sc.accounts,
      statements: sc.statements,
      scopeAccountId: null,
    });
    expect(combined.some((i) => i.kind === "budget_pace")).toBe(true);
    expect(combined.find((i) => i.kind === "card_due")?.subjectId).toBe("acct-c");
    const both = pickInsights(tagged, period, result, bridge, sc.nowMs, false, {
      budgets: sc.budgets,
      accounts: sc.accounts,
      statements: sc.statements,
      scopeAccountId: null,
      scopeAccountIds: ["acct-b", "acct-c"],
    });
    expect(both.some((i) => i.kind === "budget_pace")).toBe(false);
    expect(both.find((i) => i.kind === "card_due")).toMatchObject({ subjectId: "acct-c", count: 2, isOverdue: true });
    const filtered = pickInsights(tagged, period, result, bridge, sc.nowMs, false, {
      budgets: sc.budgets,
      accounts: sc.accounts,
      statements: sc.statements,
      scopeAccountId: null,
      scopeAccountIds: ["acct-b", "acct-e"],
    });
    expect(filtered.some((i) => i.kind === "budget_pace")).toBe(false);
    expect(filtered.find((i) => i.kind === "card_due")).toMatchObject({ subjectId: "acct-b", count: 1 });
  });
});
