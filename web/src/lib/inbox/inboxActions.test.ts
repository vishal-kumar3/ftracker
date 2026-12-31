import { afterEach, describe, expect, it, vi } from "vitest";
import { approveInboxItem, discardInboxItem } from "../api/parity/inbox";
import { attempt, rejectionMessage } from "./inboxActions";

const session = { baseUrl: "http://phone.test:8080", pin: "1234" };

function stubPhone(status: number, body: unknown): ReturnType<typeof vi.fn> {
  const fetchMock = vi.fn(async () => new Response(JSON.stringify(body), { status }));
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("inbox action outcomes", () => {
  it("returns the phone's mutation version on success", async () => {
    stubPhone(200, { id: "t1", updatedAtEpochMs: 99 });
    const outcome = await attempt(() => discardInboxItem(session, "t1", 5));
    expect(outcome).toEqual({ ok: true, value: { id: "t1", updatedAtEpochMs: 99 } });
  });

  it("asks for a card limit when the phone answers credit_limit_required with an account", async () => {
    stubPhone(422, { error: "credit_limit_required", accountId: "acc-9", periodEndEpochMs: null });
    const outcome = await attempt(() => approveInboxItem(session, "t1", { updatedAtEpochMs: 5 }));
    expect(outcome).toEqual({ ok: false, reason: "limit", accountId: "acc-9" });
  });

  it("treats 409 and state mismatches as a conflict, so the store reloads instead of overwriting", async () => {
    stubPhone(409, { id: "t1", currentUpdatedAtEpochMs: 80 });
    expect(await attempt(() => discardInboxItem(session, "t1", 5))).toEqual({ ok: false, reason: "conflict" });

    stubPhone(422, { error: "not_pending", accountId: null, periodEndEpochMs: null });
    expect(await attempt(() => approveInboxItem(session, "t1", { updatedAtEpochMs: 5 }))).toEqual({
      ok: false,
      reason: "conflict",
    });
  });

  it("sends the category and limit only when given", async () => {
    const fetchMock = stubPhone(200, { id: "t1", updatedAtEpochMs: 9 });
    await attempt(() => approveInboxItem(session, "t1", { categoryId: "dining", updatedAtEpochMs: 5 }));
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    const body = JSON.parse(String(init.body)) as { categoryId: string; updatedAtEpochMs: number };
    // The version read goes in the query; the body gets a newer write stamp.
    expect(url).toBe("http://phone.test:8080/api/v1/inbox/t1/approve?expectedUpdatedAtEpochMs=5");
    expect(Object.keys(body)).toEqual(["categoryId", "updatedAtEpochMs"]);
    expect(body.updatedAtEpochMs).toBeGreaterThan(5);
  });

  it("maps unknown rejections to plain words", () => {
    expect(rejectionMessage("not_in_inbox")).toBe("That spend is no longer in the Inbox.");
    expect(rejectionMessage("something_new")).toBe("The phone could not do that. Nothing was changed.");
  });
});
