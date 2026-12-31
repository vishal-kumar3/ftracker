import { describe, expect, it } from "vitest";
import { cardLookOf, javaStringHash } from "./cardLook";

describe("cardLookOf", () => {
  it("uses the stored colour when it matches a look, ignoring case", () => {
    expect(cardLookOf("#8e2c59", "acc-1")).toBe("plum");
    expect(cardLookOf("#1C6A5D", "acc-1")).toBe("teal");
  });

  it("falls back to a stable pick from the account id", () => {
    const first = cardLookOf(null, "synthetic-card-A");
    expect(cardLookOf("#000000", "synthetic-card-A")).toBe(first);
    expect(cardLookOf(null, "synthetic-card-A")).toBe(first);
  });

  it("matches Java hashing so both platforms pick the same look", () => {
    expect(javaStringHash("a")).toBe(97);
    expect(javaStringHash("ab")).toBe(3105);
    expect(javaStringHash("polygenelubricants")).toBe(-2147483648);
    expect(cardLookOf(null, "polygenelubricants")).toBe("ink");
  });
});
