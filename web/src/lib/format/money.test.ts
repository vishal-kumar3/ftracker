import { describe, expect, it } from "vitest";
import { formatOccurredCompact } from "./money";

describe("formatOccurredCompact", () => {
  it("omits year for dates in the current year", () => {
    const now = new Date(2026, 6, 17);
    const actual = formatOccurredCompact(Date.UTC(2026, 6, 10, 8, 30), now);
    expect(actual.includes("2026")).toBe(false);
    expect(actual.length).toBeGreaterThan(0);
  });

  it("includes year for dates outside the current year", () => {
    const now = new Date(2026, 6, 17);
    const actual = formatOccurredCompact(Date.UTC(2025, 11, 1, 10, 0), now);
    expect(actual.includes("2025")).toBe(true);
  });
});
