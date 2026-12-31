import { describe, expect, it } from "vitest";
import { hrefFor, parseHash, sectionFor } from "./router";

describe("parseHash", () => {
  it("maps the new screens", () => {
    expect(parseHash("")).toEqual({ name: "overview" });
    expect(parseHash("#/inbox")).toEqual({ name: "inbox" });
    expect(parseHash("#/ledger/month/2026-12")).toEqual({ name: "month", month: "2026-12" });
    expect(parseHash("#/ledger/month/2026-13")).toEqual({ name: "month", month: null });
    expect(parseHash("#/cards/abc%20d")).toEqual({ name: "card", accountId: "abc d" });
    expect(parseHash("#/organise/categories")).toEqual({ name: "organise", tab: "categories" });
    expect(parseHash("#/organise/merchants/m1")).toEqual({ name: "merchant", counterpartyId: "m1" });
    expect(parseHash("#/settings")).toEqual({ name: "settings" });
  });

  it("redirects hashes from earlier builds", () => {
    expect(parseHash("#/review")).toEqual({ name: "inbox" });
    expect(parseHash("#/budgets")).toEqual({ name: "organise", tab: "budgets" });
    expect(parseHash("#/rules")).toEqual({ name: "organise", tab: "rules" });
    expect(parseHash("#/counterparties")).toEqual({ name: "organise", tab: "merchants" });
    expect(parseHash("#/counterparties/m1")).toEqual({ name: "merchant", counterpartyId: "m1" });
  });

  it("falls back to Home for unknown or malformed hashes", () => {
    expect(parseHash("#/nope")).toEqual({ name: "overview" });
    expect(parseHash("#/cards/%E0%A4%A")).toEqual({ name: "card", accountId: "%E0%A4%A" });
  });

  it("round-trips through hrefFor", () => {
    expect(hrefFor(parseHash("#/review"))).toBe("#/inbox");
    expect(hrefFor(parseHash("#/organise/merchants/m1"))).toBe("#/organise/merchants/m1");
  });

  it("assigns every route to one rail section", () => {
    expect(sectionFor({ name: "month", month: null })).toBe("spends");
    expect(sectionFor({ name: "card", accountId: "a" })).toBe("accounts");
    expect(sectionFor({ name: "merchant", counterpartyId: "m" })).toBe("organise");
  });
});
