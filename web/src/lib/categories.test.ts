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

describe("custom category emoji", () => {
  const catalog = [
    { id: "dining", label: "Dining", isBuiltIn: true, emoji: null },
    { id: "gym", label: "Gym", isBuiltIn: false, emoji: "🏋️" },
    { id: "pets", label: "Pets", isBuiltIn: false },
  ];

  it("prefixes the emoji for custom categories only", () => {
    expect(catalogOptions(catalog)).toEqual([
      { id: "dining", label: "Dining" },
      { id: "gym", label: "🏋️ Gym" },
      { id: "pets", label: "Pets" },
    ]);
    expect(labelCategory("gym", catalog)).toBe("🏋️ Gym");
    expect(labelCategory("dining", catalog)).toBe("Dining");
  });

  it("does not double the emoji when given catalogOptions output", () => {
    expect(labelCategory("gym", catalogOptions(catalog))).toBe("🏋️ Gym");
  });

  it("ignores an emoji on a built-in", () => {
    expect(labelCategory("dining", [{ id: "dining", label: "Dining", isBuiltIn: true, emoji: "🍔" }])).toBe("Dining");
  });
});

describe("labelCategory", () => {
  it("prefers catalog labels and falls back to capitalization", () => {
    expect(labelCategory(null)).toBe("Uncategorized");
    expect(labelCategory("pets", [{ id: "pets", label: "Pets & vet" }])).toBe("Pets & vet");
    expect(labelCategory("travel")).toBe("Travel");
  });
});
