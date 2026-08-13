import { catalogOptions, type CategoryOption } from "../categories";

export type CategoryBudget = {
  categoryId: string;
  amountMinor: number;
};

const STORAGE_KEY = "ftracker.categoryBudgets.v1";

export const BUDGETABLE_CATEGORIES: readonly string[] = catalogOptions([])
  .map((row) => row.id)
  .filter((id: string): boolean => isBudgetable(id));

export function isBudgetable(categoryId: string): boolean {
  return (
    categoryId !== "income" &&
    categoryId !== "transfer" &&
    categoryId !== "refund" &&
    categoryId !== "cashback" &&
    categoryId !== "repayment"
  );
}

export function budgetableCatalog(
  catalog: readonly { id: string; label: string }[]
): readonly CategoryOption[] {
  return catalogOptions(catalog).filter((row) => isBudgetable(row.id));
}

export function loadBudgets(): CategoryBudget[] {
  try {
    const raw: string | null = localStorage.getItem(STORAGE_KEY);
    if (raw === null) {
      return [];
    }
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) {
      return [];
    }
    return parsed.filter(isCategoryBudget);
  } catch {
    return [];
  }
}

export function saveBudgets(budgets: CategoryBudget[]): void {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(budgets));
}

export function upsertBudget(
  budgets: readonly CategoryBudget[],
  categoryId: string,
  amountMinor: number
): CategoryBudget[] {
  const cleaned: CategoryBudget[] = budgets.filter(
    (row: CategoryBudget): boolean => row.categoryId !== categoryId
  );
  if (amountMinor <= 0 || !isBudgetable(categoryId)) {
    return cleaned;
  }
  return [...cleaned, { categoryId, amountMinor }].sort((a, b) =>
    a.categoryId.localeCompare(b.categoryId)
  );
}

export function totalBudgetMinor(budgets: readonly CategoryBudget[]): number {
  return budgets.reduce((sum: number, row: CategoryBudget) => sum + row.amountMinor, 0);
}

function isCategoryBudget(value: unknown): value is CategoryBudget {
  if (typeof value !== "object" || value === null) {
    return false;
  }
  const row = value as Record<string, unknown>;
  return (
    typeof row.categoryId === "string" &&
    typeof row.amountMinor === "number" &&
    Number.isFinite(row.amountMinor) &&
    row.amountMinor > 0
  );
}
