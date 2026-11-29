export const MAX_TAGS = 8;
const MAX_TAG_LENGTH = 32;

/** Lowercase, trim, dedupe, cap length — mirrors phone TransactionTags.normalize. */
export function normalizeTags(rawTags: readonly string[]): string[] {
  const seen = new Set<string>();
  const out: string[] = [];
  for (const raw of rawTags) {
    const tag = raw.trim().toLowerCase();
    if (tag.length === 0 || tag.length > MAX_TAG_LENGTH || seen.has(tag)) {
      continue;
    }
    seen.add(tag);
    out.push(tag);
    if (out.length >= MAX_TAGS) {
      break;
    }
  }
  return out;
}

export function parseTagsInput(value: string): string[] {
  return normalizeTags(value.split(","));
}

export function formatTagsInput(tags: readonly string[]): string {
  return tags.join(", ");
}
