import { describe, expect, it } from "vitest";
import { CATEGORIES } from "../../categories";
import { ICONS } from "./icons";
import {
  CATEGORY_VISUALS, UNCATEGORISED, amountParts, bankMark, budgetProgress, categoryVisual, joinLabel,
} from "./logic";

describe("amountParts", () => {
  it("splits whole and paise with sign and spoken label", () => {
    expect(amountParts(124950, "debit", true)).toEqual({ whole: "−₹1,249", cents: ".50", label: "Debit ₹1,249.50" });
    expect(amountParts(240040, "credit", true)).toEqual({ whole: "+₹2,400", cents: ".40", label: "Credit ₹2,400.40" });
    expect(amountParts(13633200, "neutral", true).whole).toBe("₹1,36,332");
    expect(amountParts(-34900, "overdue", false)).toEqual({ whole: "₹349", cents: ".00", label: "Overdue ₹349.00" });
    expect(amountParts(-240040, "credit", true)).toEqual({ whole: "+₹2,400", cents: ".40", label: "Credit ₹2,400.40" });
  });
});

describe("budgetProgress", () => {
  it("matches Android thresholds and rounding", () => {
    expect(budgetProgress(412000, 600000)).toMatchObject({ percent: 69, state: "under", remainingMinor: 188000 });
    expect(budgetProgress(8449, 10000)).toMatchObject({ percent: 84, state: "under" });
    expect(budgetProgress(8450, 10000)).toMatchObject({ percent: 85, state: "near" });
    expect(budgetProgress(10000, 10000)).toMatchObject({ percent: 100, state: "near", remainingMinor: 0 });
    expect(budgetProgress(10001, 10000)).toMatchObject({ percent: 100, state: "over", overMinor: 1 });
    expect(budgetProgress(368500, 300000)).toMatchObject({ percent: 123, state: "over", overMinor: 68500 });
  });
  it("is safe for a zero cap and negative spend", () => {
    expect(budgetProgress(0, 0)).toEqual({ percent: 0, state: "under", remainingMinor: 0, overMinor: 0 });
    expect(budgetProgress(500, 0)).toMatchObject({ percent: 0, state: "over", overMinor: 500 });
    expect(budgetProgress(-500, 1000)).toMatchObject({ percent: 0, state: "under", remainingMinor: 1000 });
  });
});

describe("categoryVisual", () => {
  it("covers every built-in id with a real icon", () => {
    for (const id of CATEGORIES) {
      expect(CATEGORY_VISUALS.has(id), id).toBe(true);
      expect(ICONS[categoryVisual(id).icon].length, id).toBeGreaterThan(0);
    }
  });
  it("falls back for uncategorised and custom ids", () => {
    expect(categoryVisual(null)).toBe(UNCATEGORISED);
    expect(categoryVisual("")).toBe(categoryVisual("other"));
    expect(categoryVisual("constructor").icon).toBe("circle-dashed");
  });
});

describe("bankMark", () => {
  it("maps known banks, falls back to two letters, then ?", () => {
    expect(bankMark(" axis ").monogram).toBe("AX");
    expect(bankMark("cash").monogram).toBe("₹");
    expect(bankMark("yesbank")).toEqual({ monogram: "YE", fg: "var(--c-cat-other)", bg: "var(--c-cat-other-bg)" });
    expect(bankMark("x").monogram).toBe("?");
    expect(bankMark(null).monogram).toBe("?");
  });
});

describe("joinLabel", () => {
  it("skips blanks", () => {
    expect(joinLabel(["Zomato", " ", null, "AXIS ••1234", undefined, "−₹1,249.50"])).toBe("Zomato, AXIS ••1234, −₹1,249.50");
  });
});
