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
] as const;

export function labelCategory(categoryId: string | null): string {
  if (categoryId === null || categoryId === "") {
    return "Uncategorized";
  }
  return categoryId.charAt(0).toUpperCase() + categoryId.slice(1);
}
