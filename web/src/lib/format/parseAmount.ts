/** "1,250", "₹1250.5", " 520 " → paise. Null for anything that is not a positive amount with at most 2 decimals. */
export function parseRupeesToMinor(text: string): number | null {
  const cleaned: string = text.replace(/[₹,\s]/g, "");
  if (!/^\d+(\.\d{1,2})?$/.test(cleaned)) {
    return null;
  }
  const minor: number = Math.round(Number(cleaned) * 100);
  return minor > 0 && Number.isSafeInteger(minor) ? minor : null;
}
