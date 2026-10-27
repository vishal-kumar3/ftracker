import { afterEach, describe, expect, it, vi } from "vitest";
import { fetchCategories, putCategories, type Session } from "./syncClient";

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
