import { describe, expect, it } from "vitest";
import { parseRupeesToMinor } from "./parseAmount";

describe("parseRupeesToMinor", () => {
  it("reads rupee text into paise", () => {
    expect(parseRupeesToMinor("520")).toBe(52_000);
    expect(parseRupeesToMinor("₹1,250.5")).toBe(125_050);
    expect(parseRupeesToMinor(" 12.34 ")).toBe(1234);
  });

  it("rejects zero, negatives, extra decimals and words", () => {
    expect(parseRupeesToMinor("0")).toBeNull();
    expect(parseRupeesToMinor("-5")).toBeNull();
    expect(parseRupeesToMinor("1.234")).toBeNull();
    expect(parseRupeesToMinor("coffee")).toBeNull();
    expect(parseRupeesToMinor("")).toBeNull();
  });
});
