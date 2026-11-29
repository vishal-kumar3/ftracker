import { readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import { hdfcDateToEpochMs } from "./hdfc_credit_card_parser";
import { parseStatementText } from "./registry";
import {
  parseSliceCreditCardStatementText,
  tryParseSliceCreditCardStatement,
} from "./slice_credit_card_parser";

const root: string = resolve(dirname(fileURLToPath(import.meta.url)), "../../../../");
const fixtureText: string = readFileSync(
  resolve(root, "statement_examples/SLICE_CREDIT_CARD/sample.txt"),
  "utf8"
);
/** pdf.js `rebuildLines` joins items on a line with single spaces and keeps no indentation. */
const pdfjsText: string = fixtureText
  .split("\n")
  .map((line: string) => line.trim().replace(/\s+/g, " "))
  .join("\n");

describe("parseSliceCreditCardStatementText", () => {
  it("parses two-line rows in each section and checks them against the summary", () => {
    const actual = parseSliceCreditCardStatementText(fixtureText);
    expect(actual.bankCode).toBe("SLICE");
    expect(actual.accountNumber).toBe("1234");
    expect(actual.periodLabel).toBe("05/10/2026 → 04/11/2026");
    expect(actual.statementFromEpochMs).toBe(hdfcDateToEpochMs("05/10/2026"));
    expect(actual.balanceChainOk).toBe(true);
    expect(actual.warnings).toEqual([]);
    expect(actual.transactions).toHaveLength(10);
    expect(actual.transactions[0]).toMatchObject({
      type: "DEBIT",
      amountMinor: 4000,
      displayDate: "03/11/2026",
      channel: "UPI",
      merchantName: "Sample cafe",
      descriptionRaw: "Spend · Sample cafe",
    });
    expect(actual.transactions[2].merchantName).toBe("Sample mart n");
    expect(actual.transactions.slice(6).map((txn) => [txn.type, txn.amountMinor, txn.merchantName, txn.channel])).toEqual([
      ["CREDIT", 100000, null, "CARD"],
      ["CREDIT", 20000, null, "CARD"],
      ["CREDIT", 3000, null, "CARD"],
      ["CREDIT", 1250, null, "CARD"],
    ]);
    expect(actual.transactions[9].descriptionRaw).toBe("Cashback · Sample foods");
  });

  it("reads cashback, monies earned, interest, surcharge, and GST", () => {
    expect(parseSliceCreditCardStatementText(fixtureText).rewards).toEqual({
      cashbackMinor: 4250,
      pointsEarned: 3176,
      pointsLabel: "monies",
      interestMinor: 0,
      feesMinor: 450,
      gstMinor: 81,
    });
  });

  it("puts the period start in the previous year when the cycle crosses January", () => {
    const text: string = fixtureText
      .replace("5 OCT - 4 NOV", "13 DEC - 12 JAN")
      .replace("3 Nov '26 • UPI", "12 Jan '27 • UPI");
    const actual = parseSliceCreditCardStatementText(text);
    expect(actual.periodLabel).toBe("13/12/2026 → 12/01/2027");
  });

  it("moves the period end a year on when a January cycle has only December rows", () => {
    const text: string = fixtureText
      .replace("5 OCT - 4 NOV", "13 DEC - 12 JAN")
      .replace(/(\d{1,2}) (Oct|Nov) '26/g, "$1 Dec '26");
    expect(parseSliceCreditCardStatementText(text).periodLabel).toBe("13/12/2026 → 12/01/2027");
  });

  it("still parses a statement with no monies section", () => {
    const text: string = fixtureText.replace(/monies\s+Earned\s+3,176/, "");
    const actual = parseSliceCreditCardStatementText(text);
    expect(tryParseSliceCreditCardStatement(text)).not.toBeNull();
    expect(actual.rewards).toMatchObject({ pointsEarned: null, pointsLabel: null, cashbackMinor: 4250 });
  });

  it("keeps the year when a cashback row is dated a few days after the period end", () => {
    const text: string = fixtureText.replace("     2 Nov '26\n", "     6 Nov '26\n");
    expect(parseSliceCreditCardStatementText(text).periodLabel).toBe("05/10/2026 → 04/11/2026");
  });

  it("keeps a December cycle in its year when a row is dated early January", () => {
    const text: string = fixtureText
      .replace("5 OCT - 4 NOV", "1 DEC - 31 DEC")
      .replace(/(\d{1,2}) (Oct|Nov) '26/g, "$1 Dec '26")
      .replace("     2 Dec '26\n", "     2 Jan '27\n");
    expect(parseSliceCreditCardStatementText(text).periodLabel).toBe("01/12/2026 → 31/12/2026");
  });

  it("parses the pdf.js text shape, including an avatar on its own line or joined to the name", () => {
    const expected = parseSliceCreditCardStatementText(fixtureText);
    const loneInitial: string = pdfjsText.replace(/^S (\d)/gm, "S\n$1");
    const joined: string = pdfjsText.replace("Sample cafe ₹40\nS 3 Nov", "S Sample cafe ₹40\n3 Nov");
    for (const text of [pdfjsText, loneInitial, joined]) {
      const actual = parseSliceCreditCardStatementText(text);
      expect(actual.transactions.map((txn) => [txn.type, txn.amountMinor, txn.merchantName])).toEqual(
        expected.transactions.map((txn) => [txn.type, txn.amountMinor, txn.merchantName])
      );
      expect(actual.balanceChainOk).toBe(true);
      expect(actual.rewards).toEqual(expected.rewards);
    }
  });

  it("accepts a curly apostrophe in row dates", () => {
    expect(parseSliceCreditCardStatementText(fixtureText.replace(/'26/g, "’26")).transactions).toHaveLength(10);
  });

  it("falls back to the cashback rows when the summary has no Cashback line", () => {
    const actual = parseSliceCreditCardStatementText(fixtureText.replace(/^Cashback\s+₹42\.50$/m, ""));
    expect(actual.rewards?.cashbackMinor).toBe(4250);
    expect(actual.warnings).toEqual([]);
  });

  it("flags rows that do not add up to the printed summary", () => {
    const actual = parseSliceCreditCardStatementText(fixtureText.replace("₹3,176.06", "₹3,216.06"));
    expect(actual.balanceChainOk).toBe(false);
    expect(actual.warnings).toEqual(["Spends rows do not add up to the statement summary"]);
  });

  it("does not claim other statements and is reachable via the registry", () => {
    const hdfcText: string = readFileSync(resolve(root, "statement_examples/HDFC_CREDIT_CARD/sample.txt"), "utf8");
    expect(tryParseSliceCreditCardStatement(hdfcText)).toBeNull();
    expect(parseStatementText(fixtureText).parserId).toBe("slice-credit-card");
  });
});
