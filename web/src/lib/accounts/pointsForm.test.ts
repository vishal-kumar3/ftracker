import { describe, expect, it } from "vitest";
import { istToday, parsePointsEntry } from "./pointsForm";

const base = { accountId: "acc-1", kind: "EARNED" as const, dateText: "2026-12-30", note: " " };

describe("parsePointsEntry", () => {
  it("builds a request dated at the start of that IST day", () => {
    const result = parsePointsEntry({ ...base, pointsText: "1250" });
    expect(result.error).toBeNull();
    expect(result.request).toEqual({
      accountId: "acc-1",
      kind: "EARNED",
      points: 1250,
      occurredAtEpochMs: Date.parse("2026-12-29T18:30:00.000Z"),
      note: null,
    });
  });

  it("rejects points that are not whole numbers in range", () => {
    expect(parsePointsEntry({ ...base, pointsText: "0" }).error).not.toBeNull();
    expect(parsePointsEntry({ ...base, kind: "BALANCE", pointsText: "0" }).error).toBeNull();
    expect(parsePointsEntry({ ...base, pointsText: "12.5" }).error).not.toBeNull();
    expect(parsePointsEntry({ ...base, pointsText: "100000001" }).error).not.toBeNull();
  });

  it("rejects a date that is not yyyy-mm-dd", () => {
    expect(parsePointsEntry({ ...base, pointsText: "10", dateText: "30/12/2026" }).error).not.toBeNull();
  });

  it("refuses a future date and keeps today's current time", () => {
    const now = Date.parse("2026-12-30T20:00:00.000Z"); // 2026-12-31 01:30 IST
    expect(parsePointsEntry({ ...base, pointsText: "10", dateText: "2027-01-01" }, now).error).not.toBeNull();
    expect(parsePointsEntry({ ...base, pointsText: "10", dateText: "2026-12-31" }, now).request?.occurredAtEpochMs).toBe(now);
  });

  it("formats today in IST", () => {
    expect(istToday(new Date("2026-12-30T20:00:00.000Z"))).toBe("2026-12-31");
  });
});
