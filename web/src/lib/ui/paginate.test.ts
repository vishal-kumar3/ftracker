import { describe, expect, it } from "vitest";
import { clampPage, paginate } from "./paginate";

describe("paginate", () => {
  it("slices and clamps to last page when page is too high", () => {
    const input = [1, 2, 3, 4, 5];
    const actual = paginate(input, 99, 2);
    expect(actual.page).toBe(3);
    expect(actual.items).toEqual([5]);
    expect(actual.from).toBe(5);
    expect(actual.to).toBe(5);
    expect(actual.pageCount).toBe(3);
  });

  it("returns empty slice for empty input", () => {
    const actual = paginate([], 1, 25);
    expect(actual.items).toEqual([]);
    expect(actual.pageCount).toBe(0);
    expect(actual.from).toBe(0);
    expect(actual.to).toBe(0);
  });

  it("clampPage stays within bounds", () => {
    expect(clampPage(0, 4)).toBe(1);
    expect(clampPage(9, 4)).toBe(4);
    expect(clampPage(2, 0)).toBe(1);
  });
});
