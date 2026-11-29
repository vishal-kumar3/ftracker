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
