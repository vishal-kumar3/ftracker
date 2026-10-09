import type { SyncTransaction } from "../api/types";
import { monthBounds, spendContributionMinor } from "./aggregates";
import { matchesLedgerSearch } from "./ledgerSearch";

export type DashboardFilters = {
  searchQuery: string;
  categoryFilter: string;
  uncategorizedOnly: boolean;
  /** Empty means all accounts. */
  accountIds: string[];
  /** Empty means all merchants. Exact match on merchantName. */
  merchantNames: string[];
  /** Inclusive calendar day `YYYY-MM-DD`, empty = open start. */
  dateFrom: string;
  /** Inclusive calendar day `YYYY-MM-DD`, empty = open end. */
  dateTo: string;
};

export const DEFAULT_DASHBOARD_FILTERS: DashboardFilters = {
  searchQuery: "",
  categoryFilter: "all",
  uncategorizedOnly: false,
  accountIds: [],
  merchantNames: [],
  dateFrom: "",
  dateTo: "",
};

export type PeriodTotals = {
  debitMinor: number;
  creditMinor: number;
  netMinor: number;
  debitCount: number;
  creditCount: number;
  transferCount: number;
  totalCount: number;
};

export type MerchantSpend = {
  merchantName: string;
  amountMinor: number;
  count: number;
};

function parseDayStartMs(isoDate: string): number | null {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(isoDate)) {
    return null;
  }
  const [yearText, monthText, dayText] = isoDate.split("-");
  const year: number = Number(yearText);
  const month: number = Number(monthText) - 1;
  const day: number = Number(dayText);
  const ms: number = new Date(year, month, day).getTime();
  return Number.isFinite(ms) ? ms : null;
}

function parseDayEndMs(isoDate: string): number | null {
  const start: number | null = parseDayStartMs(isoDate);
  if (start === null) {
    return null;
  }
  return start + 24 * 60 * 60 * 1000;
}

/** Resolved `[startMs, endMs)` window; null means no date bound on that side. */
export function resolveDateBounds(filters: DashboardFilters): {
  startMs: number | null;
  endMs: number | null;
} {
  return {
    startMs: filters.dateFrom ? parseDayStartMs(filters.dateFrom) : null,
    endMs: filters.dateTo ? parseDayEndMs(filters.dateTo) : null,
  };
}

export function monthPresetToDates(monthValue: string): { dateFrom: string; dateTo: string } {
  if (monthValue === "all" || !/^\d{4}-\d{2}$/.test(monthValue)) {
    return { dateFrom: "", dateTo: "" };
  }
  const [yearText, monthText] = monthValue.split("-");
  const year: number = Number(yearText);
  const monthIndex: number = Number(monthText) - 1;
  const { startMs, endMs } = monthBounds(year, monthIndex);
  const start = new Date(startMs);
  const lastDay = new Date(endMs - 1);
  const pad = (n: number): string => String(n).padStart(2, "0");
  return {
    dateFrom: `${start.getFullYear()}-${pad(start.getMonth() + 1)}-${pad(start.getDate())}`,
    dateTo: `${lastDay.getFullYear()}-${pad(lastDay.getMonth() + 1)}-${pad(lastDay.getDate())}`,
  };
}

export function datesToMonthPreset(dateFrom: string, dateTo: string): string {
  if (!dateFrom || !dateTo) {
    return "all";
  }
  const start: number | null = parseDayStartMs(dateFrom);
  const endExclusive: number | null = parseDayEndMs(dateTo);
  if (start === null || endExclusive === null) {
    return "all";
  }
  const startDate = new Date(start);
  if (startDate.getDate() !== 1) {
    return "all";
  }
  const { startMs, endMs } = monthBounds(startDate.getFullYear(), startDate.getMonth());
  if (start === startMs && endExclusive === endMs) {
    return `${startDate.getFullYear()}-${String(startDate.getMonth() + 1).padStart(2, "0")}`;
  }
  return "all";
}

export function hasActiveDashboardFilters(filters: DashboardFilters): boolean {
  return (
    filters.searchQuery.trim() !== "" ||
    filters.categoryFilter !== "all" ||
    filters.uncategorizedOnly ||
    filters.accountIds.length > 0 ||
    filters.merchantNames.length > 0 ||
    filters.dateFrom !== "" ||
    filters.dateTo !== ""
  );
}

export function applyDashboardFilters(
  rows: readonly SyncTransaction[],
  filters: DashboardFilters
): SyncTransaction[] {
  const { startMs, endMs } = resolveDateBounds(filters);
  const accountSet: Set<string> | null =
    filters.accountIds.length > 0 ? new Set(filters.accountIds) : null;
  const merchantSet: Set<string> | null =
    filters.merchantNames.length > 0
      ? new Set(filters.merchantNames.map((name) => name.toLowerCase()))
      : null;
  return rows.filter((row) => {
    if (!matchesLedgerSearch(row, filters.searchQuery)) {
      return false;
    }
    if (filters.uncategorizedOnly && row.categoryId !== null) {
      return false;
    }
    if (
      !filters.uncategorizedOnly &&
      filters.categoryFilter !== "all" &&
      row.categoryId !== filters.categoryFilter
    ) {
      return false;
    }
    if (accountSet !== null && (row.accountId === null || !accountSet.has(row.accountId))) {
      return false;
    }
    if (merchantSet !== null) {
      const name: string = (row.merchantName ?? "").trim().toLowerCase();
      if (name.length === 0 || !merchantSet.has(name)) {
        return false;
      }
    }
    if (startMs !== null && row.occurredAtEpochMs < startMs) {
      return false;
    }
    if (endMs !== null && row.occurredAtEpochMs >= endMs) {
      return false;
    }
    return true;
  });
}

export function uniqueMerchantNames(rows: readonly SyncTransaction[]): string[] {
  const names = new Set<string>();
  for (const row of rows) {
    const name: string = row.merchantName?.trim() ?? "";
    if (name.length > 0) {
      names.add(name);
    }
  }
  return [...names].sort((a, b) => a.localeCompare(b, undefined, { sensitivity: "base" }));
}

export function sumPeriodTotals(rows: readonly SyncTransaction[]): PeriodTotals {
  let debitMinor = 0;
  let creditMinor = 0;
  let debitCount = 0;
  let creditCount = 0;
  let transferCount = 0;
  for (const row of rows) {
    if (row.deletedAtEpochMs !== null || row.isPossibleDuplicate === true) {
      continue;
    }
    if (row.type === "DEBIT") {
      debitMinor += row.amountMinor;
      debitCount += 1;
    } else if (row.type === "CREDIT") {
      creditMinor += row.amountMinor;
      creditCount += 1;
    } else if (row.type === "TRANSFER") {
      transferCount += 1;
    }
  }
  return {
    debitMinor,
    creditMinor,
    netMinor: creditMinor - debitMinor,
    debitCount,
    creditCount,
    transferCount,
    totalCount: debitCount + creditCount + transferCount,
  };
}

export function topMerchantsByDebit(
  rows: readonly SyncTransaction[],
  limit = 8
): MerchantSpend[] {
  const totals = new Map<string, { amountMinor: number; count: number }>();
  for (const row of rows) {
    if (
      row.deletedAtEpochMs !== null ||
      row.isPossibleDuplicate === true ||
      row.type !== "DEBIT" ||
      spendContributionMinor(row) <= 0
    ) {
      continue;
    }
    const name: string = row.merchantName?.trim() || "Unknown merchant";
    const prev = totals.get(name) ?? { amountMinor: 0, count: 0 };
    totals.set(name, {
      amountMinor: prev.amountMinor + row.amountMinor,
      count: prev.count + 1,
    });
  }
  return [...totals.entries()]
    .map(([merchantName, stats]) => ({ merchantName, ...stats }))
    .sort((a, b) => b.amountMinor - a.amountMinor)
    .slice(0, limit);
}

/** Equal-length window immediately before the selected range (for trend compare). */
export function previousEqualRange(
  dateFrom: string,
  dateTo: string
): { dateFrom: string; dateTo: string } | null {
  const startMs: number | null = parseDayStartMs(dateFrom);
  const endMs: number | null = parseDayEndMs(dateTo);
  if (startMs === null || endMs === null || endMs <= startMs) {
    return null;
  }
  const duration: number = endMs - startMs;
  const prevEnd: number = startMs;
  const prevStart: number = prevEnd - duration;
  const pad = (n: number): string => String(n).padStart(2, "0");
  const from = new Date(prevStart);
  const to = new Date(prevEnd - 1);
  return {
    dateFrom: `${from.getFullYear()}-${pad(from.getMonth() + 1)}-${pad(from.getDate())}`,
    dateTo: `${to.getFullYear()}-${pad(to.getMonth() + 1)}-${pad(to.getDate())}`,
  };
}

export function parseStoredFilters(raw: string | null): DashboardFilters {
  if (raw === null) {
    return { ...DEFAULT_DASHBOARD_FILTERS };
  }
  try {
    const parsed = JSON.parse(raw) as Partial<DashboardFilters> & {
      monthFilter?: string;
      accountFilter?: string;
    };
    // Migrate legacy ledger-only shape.
    let dateFrom: string =
      typeof parsed.dateFrom === "string" ? parsed.dateFrom : "";
    let dateTo: string = typeof parsed.dateTo === "string" ? parsed.dateTo : "";
    if (!dateFrom && !dateTo && typeof parsed.monthFilter === "string") {
      const migrated = monthPresetToDates(parsed.monthFilter);
      dateFrom = migrated.dateFrom;
      dateTo = migrated.dateTo;
    }
    let accountIds: string[] = Array.isArray(parsed.accountIds)
      ? parsed.accountIds.filter((id): id is string => typeof id === "string")
      : [];
    if (
      accountIds.length === 0 &&
      typeof parsed.accountFilter === "string" &&
      parsed.accountFilter !== "all"
    ) {
      accountIds = [parsed.accountFilter];
    }
    return {
      searchQuery: typeof parsed.searchQuery === "string" ? parsed.searchQuery : "",
      categoryFilter: typeof parsed.categoryFilter === "string" ? parsed.categoryFilter : "all",
      uncategorizedOnly: parsed.uncategorizedOnly === true,
      accountIds,
      merchantNames: Array.isArray(parsed.merchantNames)
        ? parsed.merchantNames.filter((name): name is string => typeof name === "string")
        : [],
      dateFrom,
      dateTo,
    };
  } catch {
    return { ...DEFAULT_DASHBOARD_FILTERS };
  }
}
