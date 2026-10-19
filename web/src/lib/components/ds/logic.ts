import { formatInrFromMinor, formatInrMajor } from "../../format/money";
import type { IconName } from "./icons";

export type Visual = { icon: IconName; fg: string; bg: string };

export type AmountTone = "debit" | "credit" | "neutral" | "overdue";
export type AmountParts = { whole: string; cents: string; label: string };

const TONE_LABEL: Readonly<Record<AmountTone, string>> = {
  debit: "Debit",
  credit: "Credit",
  neutral: "Amount",
  overdue: "Overdue",
};

export function amountParts(amountMinor: number, tone: AmountTone, signed: boolean): AmountParts {
  const magnitude: number = Math.abs(amountMinor);
  const type: string = !signed || tone === "neutral" ? "" : tone === "credit" ? "CREDIT" : "DEBIT";
  const text: string = formatInrFromMinor(magnitude, type);
  const dot: number = text.lastIndexOf(".");
  return {
    whole: dot < 0 ? text : text.slice(0, dot),
    cents: dot < 0 ? "" : text.slice(dot),
    label: `${TONE_LABEL[tone]} ${formatInrMajor(magnitude)}`,
  };
}

export type BudgetState = "under" | "near" | "over";
export type BudgetProgress = {
  percent: number;
  state: BudgetState;
  remainingMinor: number;
  overMinor: number;
};

// ponytail: fixed 85% near line, same as Android BudgetProgress; switch to pace-aware once screens pass a pace fraction.
export const BUDGET_NEAR_PERCENT: number = 85;

export function budgetProgress(spentMinor: number, capMinor: number): BudgetProgress {
  const spent: number = Math.max(0, spentMinor);
  const percent: number =
    capMinor > 0 ? Math.floor((spent * 100 + Math.floor(capMinor / 2)) / capMinor) : 0;
  const state: BudgetState =
    spent > capMinor ? "over" : percent >= BUDGET_NEAR_PERCENT ? "near" : "under";
  return {
    percent,
    state,
    remainingMinor: Math.max(0, capMinor - spent),
    overMinor: Math.max(0, spent - capMinor),
  };
}

const cat = (icon: IconName, token: string): Visual => ({
  icon,
  fg: `var(--c-cat-${token})`,
  bg: `var(--c-cat-${token}-bg)`,
});

const CREDIT: Visual = { icon: "arrow-down-left", fg: "var(--c-money-credit)", bg: "var(--c-money-credit-subtle)" };
const OTHER: Visual = cat("circle-dashed", "other");
export const UNCATEGORISED: Visual = { icon: "tag", fg: "var(--c-text-tertiary)", bg: "var(--c-surface-sunken)" };

export const CATEGORY_VISUALS: ReadonlyMap<string, Visual> = new Map<string, Visual>([
  ["dining", cat("utensils", "dining")],
  ["groceries", cat("shopping-cart", "groceries")],
  ["transport", cat("car", "transport")],
  ["shopping", cat("shopping-bag", "shopping")],
  ["bills", cat("receipt", "bills")],
  ["health", cat("heart-pulse", "health")],
  ["entertainment", cat("clapperboard", "entertainment")],
  ["transfer", cat("arrow-left-right", "other")],
  ["income", CREDIT],
  ["other", OTHER],
  ["refund", { ...CREDIT, icon: "rotate-ccw" }],
  ["cashback", CREDIT],
  ["repayment", cat("arrow-left-right", "other")],
]);

export function categoryVisual(categoryId: string | null): Visual {
  if (categoryId === null || categoryId === "") {
    return UNCATEGORISED;
  }
  return CATEGORY_VISUALS.get(categoryId) ?? OTHER;
}

export type BankMarkVisual = { monogram: string; fg: string; bg: string };

const mark = (monogram: string, token: string): BankMarkVisual => ({
  monogram,
  fg: `var(--c-cat-${token})`,
  bg: `var(--c-cat-${token}-bg)`,
});

const BANK_MARKS: ReadonlyMap<string, BankMarkVisual> = new Map<string, BankMarkVisual>([
  ["HDFC", mark("HD", "transport")],
  ["ICICI", mark("IC", "health")],
  ["AXIS", mark("AX", "shopping")],
  ["SBI", mark("SB", "bills")],
  ["KOTAK", { monogram: "KO", fg: "var(--c-status-overdue)", bg: "var(--c-status-overdue-subtle)" }],
  ["SLICE", mark("SL", "entertainment")],
  ["CASH", mark("₹", "groceries")],
]);

const UNKNOWN_BANK: BankMarkVisual = { monogram: "?", fg: "var(--c-text-tertiary)", bg: "var(--c-surface-sunken)" };

export function bankMark(bankCode: string | null): BankMarkVisual {
  const code: string = (bankCode ?? "").trim().toUpperCase();
  return BANK_MARKS.get(code) ?? (code.length >= 2 ? mark(code.slice(0, 2), "other") : UNKNOWN_BANK);
}

export type StatusTone = "neutral" | "accent" | "credit" | "warning" | "overdue" | "duplicate";

export const STATUS_TONES: Readonly<Record<StatusTone, Visual>> = {
  neutral: { icon: "info", fg: "var(--c-text-secondary)", bg: "var(--c-surface-sunken)" },
  accent: { icon: "sparkles", fg: "var(--c-accent-on-subtle)", bg: "var(--c-accent-subtle)" },
  credit: CREDIT,
  warning: { icon: "clock", fg: "var(--c-status-warning)", bg: "var(--c-status-warning-subtle)" },
  overdue: { icon: "triangle-alert", fg: "var(--c-status-overdue)", bg: "var(--c-status-overdue-subtle)" },
  duplicate: { icon: "layers", fg: "var(--c-status-duplicate)", bg: "var(--c-status-duplicate-subtle)" },
};

export function joinLabel(parts: readonly (string | null | undefined)[]): string {
  return parts
    .map((part: string | null | undefined): string => part?.trim() ?? "")
    .filter((part: string): boolean => part !== "")
    .join(", ");
}
