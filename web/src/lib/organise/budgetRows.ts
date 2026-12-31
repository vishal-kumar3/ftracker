import { currentMonthBounds, sumSpendByCategory } from "../analytics/aggregates";
import type { SyncTransaction } from "../api/types";
import type { CategoryBudget } from "../budgets/categoryBudgets";
import { budgetProgress, type BudgetProgress } from "../components/ds/logic";

export type BudgetRow = {
  categoryId: string;
  spentMinor: number;
  capMinor: number | null;
  progress: BudgetProgress | null;
};

export type BudgetPage = {
  /** Budgeted categories first (in the order given), then spend with no budget, biggest first. */
  rows: BudgetRow[];
  budgetedCapMinor: number;
  spentOnBudgetedMinor: number;
  monthSpendMinor: number;
};

/** This month's spend per category (Asia/Kolkata), same spend rules as Home. */
export function budgetPageFor(
  budgets: readonly CategoryBudget[],
  rows: readonly SyncTransaction[],
  now: Date,
): BudgetPage {
  const bounds = currentMonthBounds(now);
  const spent = new Map<string, number>(
    sumSpendByCategory(rows, bounds.startMs, bounds.endMs).map((row) => [row.categoryId, row.amountMinor]),
  );
  const budgeted: BudgetRow[] = budgets.map((budget) => {
    const spentMinor: number = spent.get(budget.categoryId) ?? 0;
    return {
      categoryId: budget.categoryId,
      spentMinor,
      capMinor: budget.amountMinor,
      progress: budgetProgress(spentMinor, budget.amountMinor),
    };
  });
  const budgetedIds = new Set(budgets.map((budget) => budget.categoryId));
  const unbudgeted: BudgetRow[] = [...spent.entries()]
    .filter(([categoryId, amount]) => !budgetedIds.has(categoryId) && amount > 0)
    .sort((a, b) => b[1] - a[1])
    .map(([categoryId, spentMinor]) => ({ categoryId, spentMinor, capMinor: null, progress: null }));
  const monthSpendMinor: number = [...spent.values()].reduce((sum, amount) => sum + amount, 0);
  return {
    rows: [...budgeted, ...unbudgeted],
    budgetedCapMinor: budgets.reduce((sum, budget) => sum + budget.amountMinor, 0),
    spentOnBudgetedMinor: budgeted.reduce((sum, row) => sum + row.spentMinor, 0),
    monthSpendMinor,
  };
}
