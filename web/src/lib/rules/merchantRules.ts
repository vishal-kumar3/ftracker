export type MerchantRule = {
  id: string;
  merchantContains: string;
  categoryId: string;
};

const STORAGE_KEY = "ftracker.merchantRules.v1";

export function loadRules(): MerchantRule[] {
  try {
    const raw: string | null = localStorage.getItem(STORAGE_KEY);
    if (raw === null) {
      return [];
    }
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) {
      return [];
    }
    return parsed.filter(isMerchantRule);
  } catch {
    return [];
  }
}

export function saveRules(rules: MerchantRule[]): void {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(rules));
}

export function matchRule(
  merchantName: string | null,
  rules: readonly MerchantRule[]
): MerchantRule | null {
  if (merchantName === null || merchantName.trim() === "") {
    return null;
  }
  const haystack: string = merchantName.toLowerCase();
  for (const rule of rules) {
    const needle: string = rule.merchantContains.trim().toLowerCase();
    if (needle !== "" && haystack.includes(needle)) {
      return rule;
    }
  }
  return null;
}

function isMerchantRule(value: unknown): value is MerchantRule {
  if (typeof value !== "object" || value === null) {
    return false;
  }
  const row = value as Record<string, unknown>;
  return (
    typeof row.id === "string" &&
    typeof row.merchantContains === "string" &&
    typeof row.categoryId === "string"
  );
}
