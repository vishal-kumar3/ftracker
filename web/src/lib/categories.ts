export const CATEGORIES: readonly string[] = [
  "dining",
  "groceries",
  "transport",
  "shopping",
  "bills",
  "health",
  "entertainment",
  "transfer",
  "income",
  "other",
  "refund",
  "cashback",
  "repayment",
] as const;

export type CategoryOption = {
  id: string;
  label: string;
};

export function catalogOptions(
  catalog: readonly { id: string; label: string }[]
): readonly CategoryOption[] {
  if (catalog.length === 0) {
    return CATEGORIES.map((id) => ({ id, label: labelCategory(id) }));
  }
  return catalog;
}

export function labelCategory(
  categoryId: string | null,
  catalog?: readonly { id: string; label: string }[]
): string {
  if (categoryId === null || categoryId === "") {
    return "Uncategorized";
  }
  const match = catalog?.find((row) => row.id === categoryId);
  if (match !== undefined) {
    return match.label;
  }
  return categoryId.charAt(0).toUpperCase() + categoryId.slice(1);
}
