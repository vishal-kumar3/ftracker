import { currentMonthBounds, spendKindOf, sumSpendByCategory } from "../analytics/aggregates";
import { istMonthKey, shiftMonthKey } from "../spends/istTime";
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

/** A category's average over the months it appears in, of the last three full IST months (the phone's "usual"). */
export function usualSpendMinor(rows: readonly SyncTransaction[], nowMs: number): Map<string, number> {
  const thisMonth: string = istMonthKey(nowMs);
  const sample: Set<string> = new Set([1, 2, 3].map((ago) => shiftMonthKey(thisMonth, -ago)));
  const totals: Map<string, Map<string, number>> = new Map();
  for (const row of rows) {
    if (row.categoryId === null || row.deletedAtEpochMs !== null || row.isPossibleDuplicate === true) continue;
    const month: string = istMonthKey(row.occurredAtEpochMs);
    if (row.amountMinor <= 0 || spendKindOf(row) !== "gross" || !sample.has(month)) continue;
    const byMonth: Map<string, number> = totals.get(row.categoryId) ?? new Map();
    byMonth.set(month, (byMonth.get(month) ?? 0) + row.amountMinor);
    totals.set(row.categoryId, byMonth);
  }
  return new Map(
    [...totals].map(([categoryId, byMonth]) => [
      categoryId,
      Math.floor([...byMonth.values()].reduce((sum, value) => sum + value, 0) / byMonth.size),
    ]),
  );
}
