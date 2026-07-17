import { readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import { parseStatementText } from "./registry";
import { parseHdfcCreditCardStatementText } from "./hdfc_credit_card_parser";

const root: string = resolve(dirname(fileURLToPath(import.meta.url)), "../../../../");
const fixtureText: string = readFileSync(
  resolve(root, "statement_examples/HDFC_CREDIT_CARD/sample.txt"),
  "utf8"
);

describe("parseHdfcCreditCardStatementText", () => {
  it("parses the sample fixture", () => {
    const actual = parseHdfcCreditCardStatementText(fixtureText);
    expect(actual.bankCode).toBe("HDFC");
    expect(actual.accountNumber).toBe("4608");
    expect(actual.transactions).toHaveLength(6);
    expect(actual.transactions.filter((txn) => txn.type === "DEBIT")).toHaveLength(5);
    expect(actual.transactions.filter((txn) => txn.type === "CREDIT")).toHaveLength(1);
    expect(actual.transactions[0].amountMinor).toBe(25400);
    expect(actual.transactions[0].instrumentType).toBe("CREDIT_CARD");
    expect(actual.transactions[3].type).toBe("CREDIT");
    expect(actual.transactions[3].amountMinor).toBe(500000);
  });

  it("is reachable via the statement registry", () => {
    const actual = parseStatementText(fixtureText);
    expect(actual.parserId).toBe("hdfc-credit-card");
    expect(actual.productLabel).toBe("HDFC credit card");
  });
});
