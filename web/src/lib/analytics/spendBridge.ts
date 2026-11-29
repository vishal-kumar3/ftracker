import type { SyncTransaction } from "../api/types";
import {
  NOT_ONE_OFF,
  ONE_OFF,
  USER_KINDS,
  debitBucket,
  spendKindOf,
  type DebitBucket,
  type SpendKind,
} from "./aggregates";

export type BridgeLine =
  | "money_out" | "own_transfer" | "bill_payment" | "investment" | "gross"
  | "refund" | "cashback" | "split_payback" | "net" | "one_off" | "everyday";

const LINES: readonly BridgeLine[] = [
  "money_out", "own_transfer", "bill_payment", "investment", "gross",
  "refund", "cashback", "split_payback", "net", "one_off", "everyday",
];

/** Money out → gross → net → everyday (whole period). Mirrors the phone's SpendBridge; amounts are positive paise. */
export type SpendBridge = {
  moneyOutMinor: number;
  ownTransferMinor: number;
  billPaymentMinor: number;
  /** Investment-tagged debits in the period, shown whether or not they are hidden from spend. */
  investmentMinor: number;
  investmentsHidden: boolean;
  grossMinor: number;
  refundMinor: number;
  cashbackMinor: number;
  splitPaybackMinor: number;
  netMinor: number;
  oneOffMinor: number;
  everydayMinor: number;
  rows: Record<BridgeLine, SyncTransaction[]>;
};

/** An untagged debit is flagged only above 3x the scope's median debit... */
export const AUTO_ONE_OFF_MULTIPLE = 3;
/** ...and at least ₹5,000, with at least 5 debits of history, so a new user is never flagged. */
export const AUTO_ONE_OFF_FLOOR_MINOR = 500_000;
export const AUTO_ONE_OFF_MIN_HISTORY = 5;

/** Median (upper middle for an even count) of the scope's spend debits over all [rows]; null with too little history. */
export function medianDebitMinor(rows: readonly SyncTransaction[], hideInvestments: boolean): number | null {
  const amounts: number[] = rows
    .filter((r) => spendKindOf(r, hideInvestments) === "gross")
    .map((r) => r.amountMinor)
    .sort((a, b) => a - b);
  return amounts.length < AUTO_ONE_OFF_MIN_HISTORY ? null : amounts[Math.floor(amounts.length / 2)];
}

/** True when tagged, or (no "not_one_off" correction) the debit is large against [medianMinor]. */
export function isOneOff(row: SyncTransaction, medianMinor: number | null): boolean {
  const tags: readonly string[] = row.tags ?? [];
  if (tags.includes(ONE_OFF)) {
    return true;
  }
  return (
    !tags.includes(NOT_ONE_OFF) &&
    medianMinor !== null &&
    row.amountMinor >= AUTO_ONE_OFF_FLOOR_MINOR &&
    row.amountMinor > AUTO_ONE_OFF_MULTIPLE * medianMinor
  );
}

/** Rows must already be scoped (`scopeRows`); the whole of [rows] is the one-off history. */
export function computeBridge(
  rows: readonly SyncTransaction[],
  startMs: number,
  endMs: number,
  hideInvestments: boolean = false
): SpendBridge {
  const median: number | null = medianDebitMinor(rows, hideInvestments);
  const by = Object.fromEntries(LINES.map((l) => [l, [] as SyncTransaction[]])) as Record<BridgeLine, SyncTransaction[]>;
  for (const row of rows) {
    if (row.occurredAtEpochMs < startMs || row.occurredAtEpochMs >= endMs) {
      continue;
    }
    if (row.deletedAtEpochMs !== null || row.isPossibleDuplicate === true) {
      continue;
    }
    if (row.type === "DEBIT") {
      by.money_out.push(row);
      const bucket: DebitBucket = debitBucket(row);
      if (bucket !== "spend") {
        by[bucket].push(row);
      }
    }
    const kind: SpendKind = spendKindOf(row, hideInvestments);
    if (kind === "gross") {
      by.gross.push(row);
      by.net.push(row);
      (isOneOff(row, median) ? by.one_off : by.everyday).push(row);
    } else if (kind !== "none") {
      by[kind].push(row);
      by.net.push(row);
    }
  }
  const sum = (l: BridgeLine): number => by[l].reduce((t, r) => t + r.amountMinor, 0);
  const gross: number = sum("gross");
  const net: number = Math.max(0, gross - sum("refund") - sum("cashback") - sum("split_payback"));
  const oneOff: number = sum("one_off");
  return {
    moneyOutMinor: sum("money_out"),
    ownTransferMinor: sum("own_transfer"),
    billPaymentMinor: sum("bill_payment"),
    investmentMinor: sum("investment"),
    investmentsHidden: hideInvestments,
    grossMinor: gross,
    refundMinor: sum("refund"),
    cashbackMinor: sum("cashback"),
    splitPaybackMinor: sum("split_payback"),
    netMinor: net,
    oneOffMinor: oneOff,
    everydayMinor: Math.max(0, net - oneOff),
    rows: by,
  };
}

/**
 * New tag list after the user picks [selected] kinds. Unticking a one-off that was only auto-flagged
 * ([wasOneOff] without the tag) stores "not_one_off"; ticking it again clears that and stores "one_off".
 */
export function applyMoneyKinds(tags: readonly string[], selected: ReadonlySet<string>, wasOneOff: boolean): string[] {
  const next: string[] = tags.filter((t) => !USER_KINDS.includes(t) && t !== NOT_ONE_OFF);
  next.push(...USER_KINDS.filter((k) => selected.has(k)));
  if (!selected.has(ONE_OFF) && wasOneOff) {
    next.push(NOT_ONE_OFF);
  }
  return next;
}
