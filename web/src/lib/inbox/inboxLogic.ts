import { istDayStartMs, istYearMonth } from "../analytics/aggregates";
import type { InboxItem } from "../api/parity/inbox";
import type { TeachSlot, TeachSpan } from "../api/parity/alerts";

export type InboxFilter = "all" | "ready" | "unsure" | "teach";
export type DateWindow = "all" | "today" | "week" | "month";

const IST_OFFSET_MS: number = 19_800_000;
const DAY_MS: number = 86_400_000;

export const TEACH_SLOTS: readonly TeachSlot[] = ["AMOUNT", "DIRECTION", "ACCOUNT", "PAYEE", "REF"];
export const REQUIRED_TEACH_SLOTS: readonly TeachSlot[] = ["AMOUNT", "DIRECTION"];

export function isReady(item: InboxItem): boolean {
  return item.confidenceBand === "HIGH";
}

export function filterItems(
  items: readonly InboxItem[],
  options: { filter: InboxFilter; accountId: string; window: DateWindow; now: number },
): InboxItem[] {
  if (options.filter === "teach") {
    return [];
  }
  return items.filter((item) => {
    if (options.filter === "ready" && !isReady(item)) return false;
    if (options.filter === "unsure" && isReady(item)) return false;
    if (options.accountId !== "" && item.accountId !== options.accountId) return false;
    return inWindow(item.occurredAtEpochMs, options.window, options.now);
  });
}

export function countByFilter(items: readonly InboxItem[], unreadable: number): Record<InboxFilter, number> {
  const ready: number = items.filter(isReady).length;
  return {
    all: items.length,
    ready,
    unsure: items.length - ready,
    teach: unreadable,
  };
}

/** Start of the IST calendar day that contains `epochMs`. */
export function istDayStart(epochMs: number): number {
  return Math.floor((epochMs + IST_OFFSET_MS) / DAY_MS) * DAY_MS - IST_OFFSET_MS;
}

export function inWindow(epochMs: number, window: DateWindow, now: number): boolean {
  if (window === "all") return true;
  if (window === "today") return epochMs >= istDayStart(now);
  if (window === "week") return epochMs >= istDayStart(now) - 6 * DAY_MS;
  const { year, monthIndex } = istYearMonth(new Date(now));
  return epochMs >= istDayStartMs(year, monthIndex, 1);
}

export type BulkPlan = {
  approvable: InboxItem[];
  skippedTransfers: number;
  skippedDuplicates: number;
  skippedNoAccount: number;
};

/** Bulk approve skips own-account moves and possible duplicates, as the phone does. */
export function bulkPlan(items: readonly InboxItem[]): BulkPlan {
  const plan: BulkPlan = { approvable: [], skippedTransfers: 0, skippedDuplicates: 0, skippedNoAccount: 0 };
  for (const item of items) {
    if (item.isTransfer) {
      plan.skippedTransfers += 1;
    } else if (item.isPossibleDuplicate) {
      plan.skippedDuplicates += 1;
    } else if (item.needsAccountChoice) {
      plan.skippedNoAccount += 1;
    } else {
      plan.approvable.push(item);
    }
  }
  return plan;
}

/** Keeps the card index inside the list after a row leaves it. */
export function clampIndex(index: number, length: number): number {
  if (length === 0) return 0;
  return Math.min(Math.max(index, 0), length - 1);
}

/** Suggested category first, then the phone's usage ranking, then the rest of the catalog. */
export function categoryChoices(
  rankedIds: readonly string[],
  catalogIds: readonly string[],
  suggested: string | null,
): string[] {
  const catalog: Set<string> = new Set(catalogIds);
  const out: string[] = [];
  const push = (id: string): void => {
    if (catalog.has(id) && !out.includes(id)) out.push(id);
  };
  if (suggested !== null) push(suggested);
  rankedIds.forEach(push);
  catalogIds.forEach(push);
  return out;
}

export type TextSegment = { text: string; hit: boolean };

/** Splits a bank message so the amount, digits and payee can be marked (not only coloured). */
export function highlightSegments(text: string, terms: readonly string[]): TextSegment[] {
  const cleaned: string[] = [...new Set(terms.map((term) => term.trim()).filter((term) => term.length > 0))];
  if (cleaned.length === 0) return [{ text, hit: false }];
  const pattern: RegExp = new RegExp(cleaned.map(escapeRegExp).join("|"), "gi");
  const segments: TextSegment[] = [];
  let last: number = 0;
  for (const match of text.matchAll(pattern)) {
    const start: number = match.index ?? 0;
    if (start > last) segments.push({ text: text.slice(last, start), hit: false });
    segments.push({ text: match[0], hit: true });
    last = start + match[0].length;
  }
  if (last < text.length) segments.push({ text: text.slice(last), hit: false });
  return segments;
}

function escapeRegExp(value: string): string {
  return value.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

/** Terms to mark in a bank message: the payee, the card digits and the amount as typed. */
export function messageHighlightTerms(item: InboxItem): string[] {
  const terms: string[] = [];
  if (item.merchantName) terms.push(item.merchantName);
  if (item.instrumentLastDigits) terms.push(item.instrumentLastDigits);
  if (item.amountMinor !== null) {
    const major: number = item.amountMinor / 100;
    terms.push(major.toFixed(2), String(Math.round(major)));
  }
  return terms;
}

/** An IST wall-clock date and time (from `<input type=date|time>`) as epoch ms. Null when invalid. */
export function istInputsToEpochMs(date: string, time: string): number | null {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date) || !/^\d{2}:\d{2}$/.test(time)) return null;
  const parsed: number = Date.parse(`${date}T${time}:00+05:30`);
  return Number.isNaN(parsed) ? null : parsed;
}

export function epochToIstInputs(epochMs: number): { date: string; time: string } {
  const iso: string = new Date(epochMs + IST_OFFSET_MS).toISOString();
  return { date: iso.slice(0, 10), time: iso.slice(11, 16) };
}

/** Slots mapped to token indexes; spans come back in token order. */
export function teachSpans(
  assignments: Partial<Record<TeachSlot, number>>,
  tokens: readonly { start: number; end: number }[],
): { spans: TeachSpan[]; missing: TeachSlot[] } {
  const spans: TeachSpan[] = [];
  for (const slot of TEACH_SLOTS) {
    const index: number | undefined = assignments[slot];
    const token: { start: number; end: number } | undefined = index === undefined ? undefined : tokens[index];
    if (token !== undefined) {
      spans.push({ start: token.start, end: token.end, slot });
    }
  }
  const missing: TeachSlot[] = REQUIRED_TEACH_SLOTS.filter((slot) => assignments[slot] === undefined);
  return { spans, missing };
}

export const TEACH_SLOT_LABEL: Record<TeachSlot, string> = {
  AMOUNT: "Amount",
  DIRECTION: "Direction",
  ACCOUNT: "Account",
  PAYEE: "Payee",
  REF: "Reference",
};

/** How many past rows of this payee were filed under this category. Deleted rows do not count. */
export function merchantHistory(
  rows: readonly { merchantName: string | null; categoryId: string | null; deletedAtEpochMs: number | null }[],
  merchantName: string | null,
  categoryId: string | null,
): number {
  if (merchantName === null || categoryId === null) return 0;
  const name: string = merchantName.trim().toLowerCase();
  return rows.filter(
    (row) =>
      row.deletedAtEpochMs === null &&
      row.categoryId === categoryId &&
      (row.merchantName ?? "").trim().toLowerCase() === name,
  ).length;
}

export function plural(count: number, one: string, many: string = `${one}s`): string {
  return `${count} ${count === 1 ? one : many}`;
}
