import { afterEach, describe, expect, it, vi } from "vitest";
import { organise } from "./organise.svelte";

describe("remember this merchant", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("saves the rule on the phone, not only in this browser", async () => {
    let sent: { rules: { merchantContains: string; categoryId: string }[] } | null = null;
    vi.stubGlobal("localStorage", { getItem: () => null, setItem: () => {}, removeItem: () => {} });
    vi.stubGlobal("fetch", async (_url: string, init?: RequestInit) => {
      if (init?.method === "PUT") sent = JSON.parse(String(init.body)) as typeof sent;
      return Response.json({ items: [] });
    });
    organise.rules = [{ id: "r1", merchantContains: "Corner Store", categoryId: "dining" }];

    await organise.remember({ baseUrl: "http://phone", pin: "0000" }, "corner store", "groceries");

    expect(sent!.rules.map((rule) => [rule.merchantContains, rule.categoryId])).toEqual([["corner store", "groceries"]]);
  });
});
