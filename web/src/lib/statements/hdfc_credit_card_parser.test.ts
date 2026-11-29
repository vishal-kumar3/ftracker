import { readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import { parseStatementText } from "./registry";
import {
  hdfcDateToEpochMs,
  parseHdfcCreditCardStatementText,
  rupeesToMinor,
} from "./hdfc_credit_card_parser";

const root: string = resolve(dirname(fileURLToPath(import.meta.url)), "../../../../");
const fixtureText: string = readFileSync(
  resolve(root, "statement_examples/HDFC_CREDIT_CARD/sample.txt"),
  "utf8"
);

describe("parseHdfcCreditCardStatementText", () => {
  it("parses rows from the real statement layout", () => {
    const actual = parseHdfcCreditCardStatementText(fixtureText);
    expect(actual.bankCode).toBe("HDFC");
    expect(actual.accountNumber).toBe("5521");
    expect(actual.periodLabel).toBe("15 Oct, 2026 → 14 Nov, 2026");
    expect(actual.statementFromEpochMs).toBe(hdfcDateToEpochMs("15/10/2026"));
    expect(actual.statementToEpochMs).toBe(hdfcDateToEpochMs("14/11/2026"));
    // The Cash Back Summary and EMI tables are not rows.
    expect(actual.transactions).toHaveLength(11);
    expect(actual.transactions.filter((txn) => txn.type === "CREDIT")).toHaveLength(5);
    expect(actual.transactions[0]).toMatchObject({ type: "CREDIT", amountMinor: 100000, merchantName: null });
    expect(actual.transactions[1]).toMatchObject({
      type: "DEBIT",
      amountMinor: 45000,
      displayDate: "22/10/2026",
      instrumentType: "CREDIT_CARD",
    });
    expect(actual.transactions[10]).toMatchObject({
      type: "DEBIT",
      amountMinor: 120000,
      descriptionRaw: "PYU*SAMPLE STOREBengaluru",
    });
    expect(actual.warnings).toEqual([]);
    expect(actual.balanceChainOk).toBe(true);
  });

  it("flags rows that do not add up to the printed purchases", () => {
    const actual = parseHdfcCreditCardStatementText(fixtureText.replace("C3,462.10", "C3,500.00"));
    expect(actual.balanceChainOk).toBe(false);
    expect(actual.warnings).toEqual(["Rows do not add up to the statement's payments and purchases"]);
  });

  it("reads cashback net of reversals, finance charges, and GST rows", () => {
    expect(parseHdfcCreditCardStatementText(fixtureText).rewards).toEqual({
      cashbackMinor: 5250,
      pointsEarned: null,
      pointsLabel: null,
      interestMinor: 4500,
      feesMinor: null,
      gstMinor: 810,
    });
  });

  it("accepts a ₹ sign and a missing PI marker, and warns when finance charges are absent", () => {
    const text: string = [
      "HDFC Bank Credit Card Statement",
      "Credit Card No. 400000XXXXXX5521",
      "05/11/2026| 10:00 SAMPLE SHOP ₹ 1,299.50",
      "06/11/2026| 00:00 5% SAMPLE CARD CB + ₹ 64.98",
      "07/11/2026| 11:00 CB SAMPLE TRADERS ₹ 500.00",
      "08/11/2026| 00:00 CB SAMPLE ELECTRONICS REFUND + ₹ 999.00",
    ].join("\n");
    const actual = parseHdfcCreditCardStatementText(text);
    expect(actual.transactions.map((txn) => [txn.type, txn.amountMinor])).toEqual([
      ["DEBIT", 129950],
      ["CREDIT", 6498],
      ["DEBIT", 50000],
      ["CREDIT", 99900],
    ]);
    expect(actual.rewards?.interestMinor).toBeNull();
    expect(actual.rewards?.cashbackMinor).toBe(6498);
    expect(actual.warnings).toEqual(["Billing period not found", "Finance charges not found"]);
  });

  it("parses the pdf.js text shape, also with the rupee glyph and the minus sign dropped", () => {
    const expected = parseHdfcCreditCardStatementText(fixtureText);
    const pdfjsText: string = fixtureText
      .split("\n")
      .map((line: string) => line.trim().replace(/\s+/g, " "))
      .join("\n");
    const noGlyph: string = pdfjsText.replace(/C ?(?=[0-9][0-9,]*\.\d{2})/g, "").replace("_ ", "");
    for (const text of [pdfjsText, noGlyph]) {
      const actual = parseHdfcCreditCardStatementText(text);
      expect(actual.transactions.map((txn) => [txn.type, txn.amountMinor])).toEqual(
        expected.transactions.map((txn) => [txn.type, txn.amountMinor])
      );
      expect(actual.balanceChainOk).toBe(true);
      expect(actual.rewards).toEqual(expected.rewards);
    }
  });

  it("converts printed rupees to exact paise", () => {
    expect(rupeesToMinor("1,299.5")).toBe(129950);
    expect(rupeesToMinor("0.29")).toBe(29);
    expect(rupeesToMinor("40")).toBe(4000);
  });

  it("is reachable via the statement registry", () => {
    const actual = parseStatementText(fixtureText);
    expect(actual.parserId).toBe("hdfc-credit-card");
    expect(actual.productLabel).toBe("HDFC credit card");
  });
});
