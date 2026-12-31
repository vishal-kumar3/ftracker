import type { SyncTransaction } from "../api/types";
import { normalizeTags } from "../transactions/tags";

export type MoneyKind =
  | "everyday"
  | "one_off"
  | "own_transfer"
  | "investment"
  | "bill_payment"
  | "income"
  | "refund"
  | "cashback"
  | "split_payback"
  | "card_payment_received";

export const KIND_LABELS: Readonly<Record<MoneyKind, string>> = {
  everyday: "Everyday",
  one_off: "One-off",
  own_transfer: "Own transfer",
  investment: "Investment",
  bill_payment: "Card bill payment",
  income: "Income",
  refund: "Refund",
  cashback: "Cashback",
  split_payback: "Split payback",
  card_payment_received: "Card payment received",
};

const DEBIT_KINDS: readonly MoneyKind[] = ["everyday", "one_off", "own_transfer", "investment", "bill_payment"];
const CREDIT_KINDS: readonly MoneyKind[] = ["income", "refund", "cashback", "split_payback", "card_payment_received"];

/** Tag written for each kind; null when the kind is the absence of a tag. */
const KIND_TAG: Readonly<Record<MoneyKind, string | null>> = {
  everyday: null,
  income: null,
  one_off: "one_off",
  own_transfer: "own_transfer",
  investment: "investment",
  bill_payment: "bill_payment",
  refund: "refund",
  cashback: "cashback",
  split_payback: "split_payback",
  card_payment_received: "repayment",
};

/** Every tag that carries a money kind. Setting a kind replaces all of these; other tags are kept. */
const KIND_TAGS: readonly string[] = [
  "one_off",
  "own_transfer",
  "investment",
  "bill_payment",
  "repayment",
  "refund",
  "cashback",
  "split_payback",
];

export function kindOptionsFor(type: string): readonly { value: MoneyKind; label: string }[] {
  const kinds: readonly MoneyKind[] = type === "CREDIT" ? CREDIT_KINDS : type === "DEBIT" ? DEBIT_KINDS : [];
  return kinds.map((value: MoneyKind) => ({ value, label: KIND_LABELS[value] }));
}

/** Precedence matches the phone and `debitBucket`: own transfer, card bill, investment, one-off. */
export function kindOf(row: Pick<SyncTransaction, "type" | "tags">): MoneyKind {
  const tags: readonly string[] = row.tags ?? [];
  if (row.type === "CREDIT") {
    if (tags.includes("refund")) return "refund";
    if (tags.includes("cashback")) return "cashback";
    if (tags.includes("split_payback")) return "split_payback";
    if (tags.includes("repayment")) return "card_payment_received";
    return "income";
  }
  if (tags.includes("own_transfer")) return "own_transfer";
  if (tags.includes("repayment") || tags.includes("bill_payment")) return "bill_payment";
  if (tags.includes("investment")) return "investment";
  if (tags.includes("one_off")) return "one_off";
  return "everyday";
}

/** Bulk change: only rows whose type offers `kind`, so a debit kind never strips a credit's refund tag. */
export function kindPlan(rows: readonly SyncTransaction[], kind: MoneyKind): { id: string; tags: string[] }[] {
  return rows
    .filter((row) => kindOptionsFor(row.type).some((option) => option.value === kind))
    .map((row) => ({ id: row.id, tags: withKind(row.tags ?? [], kind) }));
}

/** Tags after choosing `kind`: other kind tags are removed, non-kind tags (statement_only, auto_filed, ...) stay. */
export function withKind(tags: readonly string[], kind: MoneyKind): string[] {
  const kept: string[] = tags.filter((tag: string): boolean => !KIND_TAGS.includes(tag));
  const tag: string | null = KIND_TAG[kind];
  return normalizeTags(tag === null ? kept : [...kept, tag]);
}
