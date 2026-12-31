import { afterEach, describe, expect, it, vi } from "vitest";
import { SyncApiError } from "../api/syncClient";
import type { SyncTransaction } from "../api/types";
import { classifyFailure, ledger } from "./ledger.svelte";

describe("classifyFailure", () => {
  it("tells a wrong PIN, a lock, an unreachable phone and an ended session apart", () => {
    expect(classifyFailure(new SyncApiError("PIN rejected", 401), false)).toBe("wrong-pin");
    expect(classifyFailure(new SyncApiError("PIN rejected", 401), true)).toBe("session-ended");
    expect(classifyFailure(new SyncApiError("locked", 429), false)).toBe("locked");
    expect(classifyFailure(new TypeError("Failed to fetch"), false)).toBe("unreachable");
    expect(classifyFailure(new SyncApiError("server", 500), true)).toBe("other");
  });
});

describe("stale web save", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("keeps the phone's version and only overwrites when asked", async () => {
    const writes: string[] = [];
    const phoneRow = { id: "t1", categoryId: "food", updatedAtEpochMs: 500, deletedAtEpochMs: null };
    vi.stubGlobal("localStorage", { getItem: () => null, setItem: () => {}, removeItem: () => {} });
    vi.stubGlobal("fetch", async (url: string, init?: RequestInit) => {
      if (init?.method === "PUT") {
        writes.push(url);
        return writes.length === 1
          ? Response.json({ id: "t1", currentUpdatedAtEpochMs: 500 }, { status: 409 })
          : Response.json({ id: "t1", updatedAtEpochMs: Date.now() });
      }
      return Response.json({
        items: url.includes("/transactions") ? [phoneRow] : [],
        categories: [],
        nextCursor: null,
      });
    });
    ledger.session = { baseUrl: "http://phone", pin: "0000" };
    ledger.rows = new Map([["t1", { ...phoneRow, categoryId: null, updatedAtEpochMs: 1 } as SyncTransaction]]);

    await ledger.setCategory("t1", "travel");

    expect(writes).toHaveLength(1);
    expect(ledger.rows.get("t1")?.categoryId).toBe("food");
    expect(ledger.toast?.actionLabel).toBe("Save mine");

    ledger.toast?.onAction?.();
    await vi.waitFor(() => expect(ledger.rows.get("t1")?.categoryId).toBe("travel"));
    expect(writes).toHaveLength(2);
    // The stale save names the version it read; Save mine names the refreshed one; Undo names our own write.
    expect(writes[0]).toContain("expectedUpdatedAtEpochMs=1");
    expect(writes[1]).toContain("expectedUpdatedAtEpochMs=500");
    await vi.waitFor(() => expect(ledger.toast?.actionLabel).toBe("Undo"));
    const saved: number = ledger.rows.get("t1")?.updatedAtEpochMs ?? 0;
    ledger.toast?.onAction?.();
    await vi.waitFor(() => expect(writes).toHaveLength(3));
    expect(writes[2]).toContain(`expectedUpdatedAtEpochMs=${saved}`);
  });
});
