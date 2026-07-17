import { readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import * as pdfjs from "pdfjs-dist/legacy/build/pdf.mjs";
import { describe, expect, it } from "vitest";
import { scoreSbiParseAccuracy } from "./sbi_savings_accuracy";
import { rebuildLines, LINE_Y_TOLERANCE } from "./pdf_text";
import { parseSbiSavingsStatementText, sbiDateToEpochMs } from "./sbi_savings_parser";

const root: string = resolve(dirname(fileURLToPath(import.meta.url)), "../../../../");
const fixtureText: string = readFileSync(
  resolve(root, "statement_examples/SBI_SAVING_ACCOUNT/92858180205.txt"),
  "utf8"
);
const fixturePdfPath: string = resolve(
  root,
  "statement_examples/SBI_SAVING_ACCOUNT/92858180205.pdf"
);

async function extractPdfLikeApp(pdfPath: string, password: string): Promise<string> {
  const data: Uint8Array = new Uint8Array(readFileSync(pdfPath));
  const doc = await pdfjs.getDocument({ data, password, useSystemFonts: true }).promise;
  const parts: string[] = [];
  for (let pageNumber = 1; pageNumber <= doc.numPages; pageNumber++) {
    const page = await doc.getPage(pageNumber);
    const content = await page.getTextContent();
    parts.push(rebuildLines(content.items as { str?: string; transform?: number[] }[]));
  }
  await doc.destroy();
  return parts.join("\n");
}

describe("parseSbiSavingsStatementText", () => {
  it("parses the SBI savings text fixture at ≥95% accuracy", () => {
    const actual = parseSbiSavingsStatementText(fixtureText);
    const score = scoreSbiParseAccuracy(actual);
    expect(actual.header.accountNumber).toBe("41524092684");
    expect(actual.header.ifsc).toBe("SBIN0005611");
    expect(actual.header.clearBalanceMinor).toBe(1068164);
    expect(actual.balanceChainOk).toBe(true);
    expect(score.accuracyPercent).toBeGreaterThanOrEqual(95);
    expect(score.matchedCount).toBe(score.expectedCount);
  });

  it("parses the password-protected PDF via pdf.js at ≥95% accuracy", async () => {
    expect(LINE_Y_TOLERANCE).toBeGreaterThanOrEqual(2.5);
    const text: string = await extractPdfLikeApp(fixturePdfPath, "92858180205");
    const actual = parseSbiSavingsStatementText(text);
    const score = scoreSbiParseAccuracy(actual);
    expect(score.headerOk).toBe(true);
    expect(score.balanceChainOk).toBe(true);
    expect(score.accuracyPercent).toBeGreaterThanOrEqual(95);
    expect(score.missing).toEqual([]);
    expect(score.extras).toEqual([]);
  });

  it("still parses amount-only date rows when description is on the next line", () => {
    const splitText: string = [
      "Account Number    : 41524092684",
      "IFSC Code         : SBIN0005611",
      "Clear Balance                    : 10,681.64CR",
      "Statement From      : 01-04-2026 to 17-07-2026",
      "State Bank of India",
      "WDL TFR",
      "01/04/2026 01/04/2026 - 996.80 - 4,646.68",
      "UPI/DR/609125741166/amazon",
      "p/YESB/amazonpayg/You",
      "WDL TFR",
      "01/04/2026 01/04/2026 - 70.00 - 4,576.68",
      "UPI/DR/609133069207/EHTISAAM",
    ].join("\n");
    const actual = parseSbiSavingsStatementText(splitText);
    expect(actual.transactions).toHaveLength(2);
    expect(actual.transactions[0].amountMinor).toBe(99680);
    expect(actual.transactions[0].reference).toBe("609125741166");
    expect(actual.transactions[0].merchantName?.toLowerCase()).toContain("amazon");
    expect(actual.balanceChainOk).toBe(true);
  });

  it("maps txn dates to IST noon epoch", () => {
    expect(sbiDateToEpochMs("01/04/2026")).toBe(Date.UTC(2026, 3, 1, 6, 30, 0, 0));
  });
});
