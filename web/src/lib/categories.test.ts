import { catalogOptions, CATEGORIES, labelCategory } from "./categories";
import { describe, expect, it } from "vitest";

describe("catalogOptions", () => {
  it("falls back to built-in ids when the phone catalog is empty", () => {
    const actual = catalogOptions([]);
    expect(actual[0]).toEqual({ id: "dining", label: "Dining" });
    expect(actual.map((row) => row.id)).toEqual([...CATEGORIES]);
  });

  it("uses phone labels when the catalog is present", () => {
    const actual = catalogOptions([{ id: "pets", label: "Pets" }]);
    expect(actual).toEqual([{ id: "pets", label: "Pets" }]);
  });
});

describe("labelCategory", () => {
  it("prefers catalog labels and falls back to capitalization", () => {
    expect(labelCategory(null)).toBe("Uncategorized");
    expect(labelCategory("pets", [{ id: "pets", label: "Pets & vet" }])).toBe("Pets & vet");
    expect(labelCategory("travel")).toBe("Travel");
  });
});
