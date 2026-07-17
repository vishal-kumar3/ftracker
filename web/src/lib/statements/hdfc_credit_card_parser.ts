import type { ParsedBankStatement, ParsedStatementTxn } from "./types";

const CARD_DIGITS = /Card\s+Number\s*:\s*[Xx*\-•.\s]*([0-9]{4})\b/i;
const PERIOD =
  /Statement\s+Period\s*:\s*(\d{2}\/\d{2}\/\d{4})\s+to\s+(\d{2}\/\d{2}\/\d{4})/i;
const TXN_ROW =
  /^(\d{2}\/\d{2}\/\d{4})\s+(.+?)\s+([0-9,]+\.\d{2})\s*(Cr|CR)?\s*$/;

function parseAmountMinor(raw: string): number {
  return Math.round(Number(raw.replace(/,/g, "")) * 100);
}

/** IST noon for the calendar day — matches SBI import dating. */
export function hdfcDateToEpochMs(dateDdMmYyyy: string): number {
  const [dd, mm, yyyy] = dateDdMmYyyy.split("/").map((part: string) => Number(part));
  const utcMs: number = Date.UTC(yyyy, mm - 1, dd, 6, 30, 0);
  return utcMs;
}

function looksLikeHdfcCreditCard(text: string): boolean {
  return /HDFC\s+Bank\s+Credit\s+Card/i.test(text);
}

export function parseHdfcCreditCardStatementText(text: string): ParsedBankStatement {
  if (!looksLikeHdfcCreditCard(text)) {
    throw new Error("Not an HDFC Bank Credit Card statement");
  }
  const cardMatch: RegExpMatchArray | null = text.match(CARD_DIGITS);
  if (cardMatch === null) {
    throw new Error("HDFC statement: card number not found");
  }
  const lastDigits: string = cardMatch[1];
  const periodMatch: RegExpMatchArray | null = text.match(PERIOD);
  const fromLabel: string = periodMatch?.[1] ?? "";
  const toLabel: string = periodMatch?.[2] ?? "";
  const warnings: string[] = [];
  if (periodMatch === null) {
    warnings.push("Statement period not found");
  }
  const transactions: ParsedStatementTxn[] = [];
  for (const rawLine of text.split(/\r?\n/)) {
    const line: string = rawLine.trim();
    if (line.length === 0) {
      continue;
    }
    const row: RegExpMatchArray | null = line.match(TXN_ROW);
    if (row === null) {
      continue;
    }
    const displayDate: string = row[1];
    const descriptionRaw: string = row[2].replace(/\s+/g, " ").trim();
    const amountMinor: number = parseAmountMinor(row[3]);
    if (amountMinor <= 0) {
      continue;
    }
    const isCredit: boolean = (row[4] ?? "").toUpperCase() === "CR";
    const type: "DEBIT" | "CREDIT" = isCredit ? "CREDIT" : "DEBIT";
    const merchantName: string | null = isCredit
      ? null
      : descriptionRaw.split(/\s+/).slice(0, 4).join(" ").slice(0, 48) || null;
    transactions.push({
      occurredAtEpochMs: hdfcDateToEpochMs(displayDate),
      displayDate,
      type,
      amountMinor,
      channel: "CARD",
      instrumentType: "CREDIT_CARD",
      merchantName,
      reference: null,
      availableBalanceMinor: null,
      descriptionRaw,
    });
  }
  if (transactions.length === 0) {
    throw new Error("HDFC statement: no transaction rows found");
  }
  return {
    parserId: "hdfc-credit-card",
    bankCode: "HDFC",
    productLabel: "HDFC credit card",
    accountNumber: lastDigits,
    statementFromEpochMs: fromLabel ? hdfcDateToEpochMs(fromLabel) : null,
    statementToEpochMs: toLabel ? hdfcDateToEpochMs(toLabel) : null,
    periodLabel: fromLabel && toLabel ? `${fromLabel} → ${toLabel}` : "—",
    balanceChainOk: true,
    warnings,
    transactions,
  };
}

export function tryParseHdfcCreditCardStatement(text: string): ParsedBankStatement | null {
  if (!looksLikeHdfcCreditCard(text)) {
    return null;
  }
  try {
    return parseHdfcCreditCardStatementText(text);
  } catch {
    return null;
  }
}
