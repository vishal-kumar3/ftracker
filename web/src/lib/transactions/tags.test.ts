import { describe, expect, it } from "vitest";
import { formatTagsInput, normalizeTags, parseTagsInput } from "./tags";

describe("transaction tags", () => {
  it("normalizes and parses comma input", () => {
    expect(normalizeTags([" Work ", "WORK", "reimburse", ""])).toEqual([
      "work",
      "reimburse",
    ]);
    expect(parseTagsInput("Work, client, Work")).toEqual(["work", "client"]);
    expect(formatTagsInput(["work", "client"])).toBe("work, client");
  });
});
