import { readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import { parseStatementText, rewardsToSave, supportedStatementLabels } from "./registry";
import type { ParsedBankStatement } from "./types";

const root: string = resolve(dirname(fileURLToPath(import.meta.url)), "../../../../");
const fixtureText: string = readFileSync(
  resolve(root, "statement_examples/SBI_SAVING_ACCOUNT/sample.txt"),
  "utf8"
);

describe("statement parser registry", () => {
  it("lists registered parsers", () => {
    expect(supportedStatementLabels()).toEqual(
      expect.arrayContaining(["SBI savings account", "HDFC credit card", "slice credit card"])
    );
  });

  it("rejects unrecognized PDF text", () => {
    expect(() => parseStatementText("Hello from an unrelated document")).toThrow(
      /No supported statement format/
    );
  });

  it("routes the SBI savings fixture through the registry", () => {
    const actual = parseStatementText(fixtureText);
    expect(actual.parserId).toBe("sbi-savings");
    expect(actual.bankCode).toBe("SBI");
    expect(actual.productLabel).toBe("SBI savings");
    expect(actual.accountNumber).toBe("10000007310");
    expect(actual.transactions.length).toBeGreaterThan(0);
    expect(actual.transactions[0].occurredAtEpochMs).toBeGreaterThan(0);
  });
});

describe("rewardsToSave", () => {
  const rewards = {
    cashbackMinor: 2500,
    pointsEarned: 120,
    pointsLabel: null,
    interestMinor: null,
    feesMinor: null,
    gstMinor: 180,
  };
  const parsed: ParsedBankStatement = {
    parserId: "test",
    bankCode: "HDFC",
    productLabel: "Card",
    accountNumber: "XXXX1234",
    statementFromEpochMs: 1,
    statementToEpochMs: 2,
    periodLabel: "",
    transactions: [],
    balanceChainOk: true,
    warnings: [],
    rewards,
  };

  it("sends a card statement's rewards into a credit card", () => {
    expect(rewardsToSave(parsed, "CREDIT_CARD")).toEqual(rewards);
  });

  it("sends none into a bank account, without a period, or without rewards", () => {
    expect(rewardsToSave(parsed, "BANK")).toBeNull();
    expect(rewardsToSave(parsed, null)).toBeNull();
    expect(rewardsToSave({ ...parsed, statementToEpochMs: null }, "CREDIT_CARD")).toBeNull();
    expect(rewardsToSave({ ...parsed, rewards: null }, "CREDIT_CARD")).toBeNull();
  });
});

