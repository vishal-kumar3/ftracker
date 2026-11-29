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

export type CatalogRow = {
  id: string;
  label: string;
  isBuiltIn?: boolean;
  emoji?: string | null;
};

/** A custom category's emoji stands in for the icon; built-ins keep the plain label. */
function displayLabel(row: CatalogRow): string {
  return row.emoji && row.isBuiltIn !== true ? `${row.emoji} ${row.label}` : row.label;
}

export function catalogOptions(catalog: readonly CatalogRow[]): readonly CategoryOption[] {
  if (catalog.length === 0) {
    return CATEGORIES.map((id) => ({ id, label: labelCategory(id) }));
  }
  return catalog.map((row) => ({ id: row.id, label: displayLabel(row) }));
}

export function labelCategory(
  categoryId: string | null,
  catalog?: readonly CatalogRow[]
): string {
  if (categoryId === null || categoryId === "") {
    return "Uncategorized";
  }
  const match = catalog?.find((row) => row.id === categoryId);
  if (match !== undefined) {
    return displayLabel(match);
  }
  return categoryId.charAt(0).toUpperCase() + categoryId.slice(1);
}
