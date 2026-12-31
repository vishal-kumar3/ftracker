import type { SyncCategoriesReplaceBody, SyncLedgerCategory } from "../api/types";

export const CATEGORY_LABEL_MAX: number = 64;
export const CATEGORY_LIMIT: number = 64;
const EMOJI_MAX_UTF16: number = 16;
const NON_SLUG: RegExp = /[^a-z0-9]+/g;

export type CategoryChange =
  | { kind: "add"; label: string; emoji: string | null }
  | { kind: "update"; id: string; label: string; emoji: string | null }
  | { kind: "delete"; id: string };

export function categoryIdFromLabel(label: string, existingIds: ReadonlySet<string>): string {
  const base: string =
    label.trim().toLowerCase().replace(NON_SLUG, "_").replace(/^_+|_+$/g, "").slice(0, 32) || "category";
  if (!existingIds.has(base)) {
    return base;
  }
  let suffix: number = 2;
  while (existingIds.has(`${base}_${suffix}`)) {
    suffix += 1;
  }
  return `${base}_${suffix}`;
}

export function labelError(raw: string): string | null {
  const length: number = raw.trim().length;
  return length >= 1 && length <= CATEGORY_LABEL_MAX ? null : `Use 1 to ${CATEGORY_LABEL_MAX} letters.`;
}

/** Empty is allowed (no emoji). Otherwise exactly one emoji: one grapheme, at most 16 UTF-16 units. */
export function emojiError(raw: string): string | null {
  const trimmed: string = raw.trim();
  if (trimmed === "") {
    return null;
  }
  const graphemes: number = [...new Intl.Segmenter(undefined, { granularity: "grapheme" }).segment(trimmed)].length;
  return trimmed.length <= EMOJI_MAX_UTF16 && graphemes === 1 ? null : "Use one emoji.";
}

/**
 * Phone-shaped replace-all body. Custom rows send `""` to clear an emoji (`null` would keep it);
 * built-ins never carry one. Returns an error message when the change would break a phone rule.
 */
export function categoryReplaceBody(
  current: readonly SyncLedgerCategory[],
  change: CategoryChange,
): SyncCategoriesReplaceBody | { error: string } {
  const existing: SyncLedgerCategory[] = [...current].sort((a, b) => a.position - b.position);
  let next: Array<{ id: string; label: string; isBuiltIn: boolean; emoji: string | null }>;
  if (change.kind === "add") {
    if (existing.length >= CATEGORY_LIMIT) {
      return { error: `You can have at most ${CATEGORY_LIMIT} categories.` };
    }
    const id: string = categoryIdFromLabel(change.label, new Set(existing.map((row) => row.id)));
    next = [...existing.map(toRow), { id, label: change.label.trim(), isBuiltIn: false, emoji: change.emoji }];
  } else if (change.kind === "update") {
    next = existing.map((row) => {
      if (row.id !== change.id) {
        return toRow(row);
      }
      return {
        id: row.id,
        label: change.label.trim(),
        isBuiltIn: row.isBuiltIn,
        emoji: row.isBuiltIn ? null : change.emoji,
      };
    });
  } else {
    const target: SyncLedgerCategory | undefined = existing.find((row) => row.id === change.id);
    if (target === undefined || target.isBuiltIn) {
      return { error: "Built-in categories cannot be deleted." };
    }
    next = existing.filter((row) => row.id !== change.id).map(toRow);
  }
  return {
    categories: next.map((row, position) => ({
      id: row.id,
      label: row.label,
      position,
      isBuiltIn: row.isBuiltIn,
      emoji: row.isBuiltIn ? null : (row.emoji ?? ""),
    })),
  };
}

function toRow(row: SyncLedgerCategory): { id: string; label: string; isBuiltIn: boolean; emoji: string | null } {
  return { id: row.id, label: row.label, isBuiltIn: row.isBuiltIn, emoji: row.emoji ?? null };
}
