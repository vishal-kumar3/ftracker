import type { SyncAccount, SyncStatement, SyncTransaction } from "../api/types";
import { istDayStartMs } from "./aggregates";
import {
  computeBreakdown,
  currentCycle,
  daysBetween,
  istDateIso,
  type SpendPeriod,
} from "./spendComparison";

/** Mirrors AccountStatementDay.resolve: user-set day, else IST day of the latest live statement date, else null. */
export function statementDayOf(
  account: SyncAccount,
  statements: readonly SyncStatement[]
): number | null {
  if (account.kind !== "CREDIT_CARD") {
    return null;
  }
  const own: number | null = account.statementDay ?? null;
  if (own !== null && Number.isInteger(own) && own >= 1 && own <= 31) {
    return own;
  }
  let latest: number | null = null;
  for (const s of statements) {
    if (s.accountId === account.id && s.deletedAtEpochMs === null && s.statementDateEpochMs !== null) {
      latest = latest === null ? s.statementDateEpochMs : Math.max(latest, s.statementDateEpochMs);
    }
  }
  return latest === null ? null : Number(istDateIso(latest).slice(8, 10));
}

export type CardCycleRow = {
  account: SyncAccount;
  cycle: SpendPeriod;
  /** Net spend over the whole cycle (same window as the phone hero). */
  spendMinor: number;
  /** Days left including today. */
  daysLeft: number;
  /** Latest live statement, shown only because it exists. */
  lastStatement: SyncStatement | null;
};

function liveCards(accounts: readonly SyncAccount[]): SyncAccount[] {
  return accounts.filter(
    (a) => a.kind === "CREDIT_CARD" && a.deletedAtEpochMs === null && !a.isArchived && a.isApproved
  );
}

function startMs(iso: string): number {
  const [y, m, d] = iso.split("-").map(Number);
  return istDayStartMs(y, m - 1, d);
}

/** Mirrors CardCycles.rows (Combined Overview strip). */
export function cardCycleRows(
  accounts: readonly SyncAccount[],
  statements: readonly SyncStatement[],
  rows: readonly SyncTransaction[],
  nowMs: number
): CardCycleRow[] {
  const today: string = istDateIso(nowMs);
  const out: CardCycleRow[] = [];
  for (const account of liveCards(accounts)) {
    const day: number | null = statementDayOf(account, statements);
    if (day === null) {
      continue;
    }
    const cycle: SpendPeriod = currentCycle(day, nowMs);
    const own = rows.filter((r) => r.accountId === account.id);
    const live = statements
      .filter((s) => s.accountId === account.id && s.deletedAtEpochMs === null)
      .sort((a, b) => b.dueDateEpochMs - a.dueDateEpochMs);
    out.push({
      account,
      cycle,
      spendMinor: computeBreakdown(own, startMs(cycle.startDate), startMs(cycle.endDateExclusive)).netMinor,
      daysLeft: daysBetween(today, cycle.endDateExclusive),
      lastStatement: live[0] ?? null,
    });
  }
  return out;
}

/** Credit cards with no known day: a quiet nudge, never cycle facts. */
export function cardsWithoutStatementDay(
  accounts: readonly SyncAccount[],
  statements: readonly SyncStatement[]
): SyncAccount[] {
  return liveCards(accounts).filter((a) => statementDayOf(a, statements) === null);
}
