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

  it("renders the IST calendar day regardless of browser zone", () => {
    // 2026-11-30 19:00 UTC = 2026-12-01 00:30 IST
    const actual = formatOccurredCompact(Date.UTC(2026, 10, 30, 19, 0), new Date(Date.UTC(2026, 11, 5)));
    expect(actual).toContain("01 Dec");
    expect(actual).not.toContain("30 Nov");
  });

  it("compares years in IST at the new-year edge", () => {
    // 2025-12-31 19:00 UTC = 2026-01-01 00:30 IST
    const actual = formatOccurredCompact(Date.UTC(2025, 11, 31, 19, 0), new Date(Date.UTC(2026, 0, 5)));
    expect(actual).toContain("01 Jan");
    expect(actual.includes("2025")).toBe(false);
    expect(actual.includes("2026")).toBe(false);
  });
});
