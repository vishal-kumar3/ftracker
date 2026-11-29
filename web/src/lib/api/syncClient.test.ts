import { afterEach, describe, expect, it, vi } from "vitest";
import {
  deleteRewardEntry,
  fetchCategories,
  fetchRewardEntries,
  fetchStatementSummaries,
  postRewardEntry,
  putCategories,
  putPointValue,
  type Session,
} from "./syncClient";

const session: Session = { baseUrl: "http://phone.test:8080", pin: "0000" };

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("categories sync", () => {
  it("carries emoji on GET and leaves it out of a PUT that omits it", async () => {
    const fetchMock = vi.fn(
      async (_url: string, _init?: RequestInit): Promise<Response> =>
        new Response(
          JSON.stringify({
            items: [
              { id: "gym", label: "Gym", position: 0, isBuiltIn: false, updatedAtEpochMs: 1, emoji: "🏋️" },
            ],
          })
        )
    );
    vi.stubGlobal("fetch", fetchMock);
    const listed = await fetchCategories(session);
    expect(listed[0].emoji).toBe("🏋️");
    await putCategories(session, {
      categories: [{ id: "gym", label: "Gym", position: 0, isBuiltIn: false }],
    });
    const sent = JSON.parse(String(fetchMock.mock.calls[1][1]?.body));
    expect("emoji" in sent.categories[0]).toBe(false);
  });
});

describe("rewards sync", () => {
  const entry = {
    id: "e1",
    accountId: "card-a",
    kind: "EARNED",
    points: 800,
    occurredAtEpochMs: 10,
    note: null,
    updatedAtEpochMs: 11,
    deletedAtEpochMs: null,
  };

  it("lists entries with tombstones and reads a missing route as none", async () => {
    const fetchMock = vi
      .fn(async (_url: string, _init?: RequestInit): Promise<Response> => new Response(""))
      .mockResolvedValueOnce(new Response(JSON.stringify({ items: [entry, { ...entry, id: "e2", deletedAtEpochMs: 12 }] })))
      .mockResolvedValueOnce(new Response("", { status: 404, statusText: "Not Found" }));
    vi.stubGlobal("fetch", fetchMock);
    expect((await fetchRewardEntries(session)).map((e) => e.id)).toEqual(["e1", "e2"]);
    expect(String(fetchMock.mock.calls[0][0])).toBe(
      "http://phone.test:8080/api/v1/rewards?afterUpdatedAtEpochMs=0"
    );
    expect(await fetchRewardEntries(session)).toEqual([]);
  });

  it("posts, deletes, and sets the point value with the PIN", async () => {
    const fetchMock = vi
      .fn(async (_url: string, _init?: RequestInit): Promise<Response> => new Response(null, { status: 204 }))
      .mockResolvedValueOnce(new Response(JSON.stringify(entry), { status: 201 }));
    vi.stubGlobal("fetch", fetchMock);
    const created = await postRewardEntry(session, {
      accountId: "card-a",
      kind: "EARNED",
      points: 800,
      occurredAtEpochMs: 10,
      note: null,
    });
    expect(created.id).toBe("e1");
    await deleteRewardEntry(session, "e1");
    await putPointValue(session, "card-a", 250);
    await putPointValue(session, "card-a", null);
    const [postCall, deleteCall, putCall, clearCall] = fetchMock.mock.calls;
    expect(postCall[1]?.method).toBe("POST");
    expect(JSON.parse(String(postCall[1]?.body)).kind).toBe("EARNED");
    expect(new Headers(postCall[1]?.headers).get("Authorization")).toBe("Bearer 0000");
    expect(String(deleteCall[0])).toBe("http://phone.test:8080/api/v1/rewards/e1");
    expect(deleteCall[1]?.method).toBe("DELETE");
    expect(String(putCall[0])).toBe("http://phone.test:8080/api/v1/rewards/value/card-a");
    expect(JSON.parse(String(putCall[1]?.body))).toEqual({ pointValueMilliRupees: 250 });
    expect(JSON.parse(String(clearCall[1]?.body))).toEqual({ pointValueMilliRupees: null });
  });

  it("surfaces a 400 as an error", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async (): Promise<Response> => new Response(JSON.stringify({ error: "bad points" }), { status: 400 }))
    );
    await expect(putPointValue(session, "card-a", 0)).rejects.toMatchObject({ status: 400 });
  });
});

describe("statement summaries sync", () => {
  it("lists saved summaries and reads a missing route as none", async () => {
    const summary = {
      id: "s1",
      accountId: "card-a",
      sourceBankCode: "SLICE",
      periodStartEpochMs: 1,
      periodEndEpochMs: 2,
      cashbackMinor: 2500,
      pointsEarned: 120,
      pointsLabel: "monies",
      interestMinor: null,
      feesMinor: 1000,
      gstMinor: 180,
      rewardEntryId: null,
      updatedAtEpochMs: 3,
    };
    const fetchMock = vi
      .fn(async (_url: string, _init?: RequestInit): Promise<Response> => new Response(null, { status: 204 }))
      .mockResolvedValueOnce(new Response(JSON.stringify({ items: [summary] }), { status: 200 }))
      .mockResolvedValueOnce(new Response("", { status: 404, statusText: "Not Found" }));
    vi.stubGlobal("fetch", fetchMock);
    expect(await fetchStatementSummaries(session)).toEqual([summary]);
    expect(String(fetchMock.mock.calls[0][0])).toBe("http://phone.test:8080/api/v1/rewards/statements");
    expect(await fetchStatementSummaries(session)).toEqual([]);
  });
});

