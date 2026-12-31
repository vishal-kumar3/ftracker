import type { SyncCounterparty } from "../api/types";

export const PAYEE_RULE_PREFIX: string = "counterparty-";
export const RULE_TEXT_MAX: number = 128;

/** Rules a payee created on the phone carry `counterparty-<uuid>` ids. Keep the id on every save so the link survives. */
export function payeeIdOfRule(rule: { id: string }): string | null {
  return rule.id.startsWith(PAYEE_RULE_PREFIX) ? rule.id.slice(PAYEE_RULE_PREFIX.length) : null;
}

export function ruleTextError(raw: string): string | null {
  const trimmed: string = raw.trim();
  return trimmed.length >= 1 && trimmed.length <= RULE_TEXT_MAX
    ? null
    : `Use 1 to ${RULE_TEXT_MAX} characters.`;
}

/** Category a payee is usually filed under: its payee rule first (what the phone applies), then its default. */
export function usualCategoryId(
  payee: Pick<SyncCounterparty, "id" | "defaultCategoryId">,
  rules: readonly { id: string; categoryId: string }[],
): string | null {
  const rule: { id: string; categoryId: string } | undefined = rules.find((row) => payeeIdOfRule(row) === payee.id);
  return rule?.categoryId ?? payee.defaultCategoryId;
}
