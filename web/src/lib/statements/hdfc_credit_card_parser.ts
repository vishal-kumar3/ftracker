import type { ParsedBankStatement, ParsedStatementTxn, StatementRewardsSummary } from "./types";

/**
 * HDFC prints the rupee sign in a font that text extraction reads as "C"; accept ₹, or no glyph
 * at all in case an extractor drops it (the amount is still anchored at the end of the line).
 */
const RUPEE = String.raw`(?:C|₹)?\s?`;
const AMOUNT = String.raw`([0-9,]+\.\d{2})`;
const CARD_DIGITS = /Credit\s+Card\s+No\.?\s+([0-9]{0,6}[Xx*•]{2,}[0-9]{4})\b/i;
const BILLING_PERIOD =
  /Billing\s+Period\s+(\d{1,2}\s+[A-Za-z]{3},?\s+\d{4})\s*-\s*(\d{1,2}\s+[A-Za-z]{3},?\s+\d{4})/i;
/** `24/10/2026| 16:21  [EMI]  DESCRIPTION  [+] C 1,000.00  [l]` (PI marker optional). */
const TXN_ROW = new RegExp(
  String.raw`^(\d{2}/\d{2}/\d{4})\s*\|\s*\d{2}:\d{2}\s+(?:EMI\s+)?(.+?)\s+(\+\s*)?${RUPEE}${AMOUNT}(?:\s+[l●•])?\s*$`
);
/** `_ C2,056.50 + C3,462.10 + C45.00 = C2,450.60`: payments, purchases, finance charges, total. */
const DUES_EQUATION = new RegExp(
  String.raw`(?:[_\-–]\s*)?${RUPEE}${AMOUNT}\s*\+\s*${RUPEE}${AMOUNT}\s*\+\s*${RUPEE}${AMOUNT}\s*=\s*${RUPEE}${AMOUNT}`
);
/** "1% … Cashback", "5% … CB", "… Cashback Reversal"; not a merchant that merely contains "CB". */
const CASHBACK_ROW = /cashback|\bCB(?:\s+reversal)?$/i;
const GST_ROW = /^(?:IGST|CGST|SGST)\b/i;
const MONTHS: readonly string[] = [
  "jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec",
];

/** Exact paise from a printed rupee amount ("1,299.5" → 129950); no float rounding. */
export function rupeesToMinor(raw: string): number {
  const [whole, fraction = ""] = raw.replace(/,/g, "").split(".");
  return Number(whole) * 100 + Number(fraction.padEnd(2, "0").slice(0, 2));
}

/** IST noon for the calendar day — matches SBI import dating. */
export function hdfcDateToEpochMs(dateDdMmYyyy: string): number {
  const [dd, mm, yyyy] = dateDdMmYyyy.split("/").map((part: string) => Number(part));
  const utcMs: number = Date.UTC(yyyy, mm - 1, dd, 6, 30, 0);
  return utcMs;
}

/** "24 Oct, 2026" → "24/10/2026"; null when the month is not recognised. */
export function dayMonthYearToDdMmYyyy(day: string, month: string, year: string): string | null {
  const monthIndex: number = MONTHS.indexOf(month.slice(0, 3).toLowerCase());
  if (monthIndex < 0) {
    return null;
  }
  return `${day.padStart(2, "0")}/${String(monthIndex + 1).padStart(2, "0")}/${year}`;
}

function longDateToDdMmYyyy(label: string): string | null {
  const parts: RegExpMatchArray | null = label.match(/(\d{1,2})\s+([A-Za-z]{3}),?\s+(\d{4})/);
  return parts === null ? null : dayMonthYearToDdMmYyyy(parts[1], parts[2], parts[3]);
}

function looksLikeHdfcCreditCard(text: string): boolean {
  return /HDFC\s+Bank\s+Credit\s+Card/i.test(text);
}

function rewardsFrom(
  dues: RegExpMatchArray | null,
  transactions: readonly ParsedStatementTxn[]
): StatementRewardsSummary {
  let cashbackMinor: number = 0;
  let gstMinor: number = 0;
  for (const txn of transactions) {
    const sign: number = txn.type === "CREDIT" ? 1 : -1;
    const isCashback: boolean = CASHBACK_ROW.test(txn.descriptionRaw);
    // A debit only lowers cashback when it is a reversal, not a merchant that happens to say "CB".
    if (isCashback && (txn.type === "CREDIT" || /reversal/i.test(txn.descriptionRaw))) {
      cashbackMinor += sign * txn.amountMinor;
    } else if (GST_ROW.test(txn.descriptionRaw)) {
      gstMinor -= sign * txn.amountMinor;
    }
  }
  // ponytail: cashback comes from the rows (accruals minus reversals), not the "Cash Back
  // Summary" table, which repeated the same total on statements for different cycles.
  // Fees stay null: no real HDFC fee row (annual/late fee) has been seen yet; add its
  // wording here once a redacted sample has one.
  return {
    cashbackMinor: Math.max(0, cashbackMinor),
    pointsEarned: null,
    pointsLabel: null,
    interestMinor: dues === null ? null : rupeesToMinor(dues[3]),
    feesMinor: null,
    gstMinor: Math.max(0, gstMinor),
  };
}

export function parseHdfcCreditCardStatementText(text: string): ParsedBankStatement {
  if (!looksLikeHdfcCreditCard(text)) {
    throw new Error("Not an HDFC Bank Credit Card statement");
  }
  const cardMatch: RegExpMatchArray | null = text.match(CARD_DIGITS);
  if (cardMatch === null) {
    throw new Error("HDFC statement: card number not found");
  }
  const lastDigits: string = cardMatch[1].slice(-4);
  const periodMatch: RegExpMatchArray | null = text.match(BILLING_PERIOD);
  const fromDate: string | null = periodMatch === null ? null : longDateToDdMmYyyy(periodMatch[1]);
  const toDate: string | null = periodMatch === null ? null : longDateToDdMmYyyy(periodMatch[2]);
  const warnings: string[] = [];
  if (fromDate === null || toDate === null) {
    warnings.push("Billing period not found");
  }
  const transactions: ParsedStatementTxn[] = [];
  for (const rawLine of text.split(/\r?\n/)) {
    const row: RegExpMatchArray | null = rawLine.trim().match(TXN_ROW);
    if (row === null) {
      continue;
    }
    const displayDate: string = row[1];
    const descriptionRaw: string = row[2].replace(/\s+/g, " ").trim();
    const amountMinor: number = rupeesToMinor(row[4]);
    if (amountMinor <= 0) {
      continue;
    }
    const type: "DEBIT" | "CREDIT" = row[3] === undefined ? "DEBIT" : "CREDIT";
    const merchantName: string | null =
      type === "CREDIT" ? null : descriptionRaw.split(/\s+/).slice(0, 4).join(" ").slice(0, 48) || null;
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
  const dues: RegExpMatchArray | null = text.match(DUES_EQUATION);
  let balanceChainOk: boolean = true;
  if (dues === null) {
    warnings.push("Finance charges not found");
  } else {
    // Row totals must equal the printed payments/credits and purchases/debits.
    const sumOf = (type: "DEBIT" | "CREDIT"): number =>
      transactions.filter((txn) => txn.type === type).reduce((total, txn) => total + txn.amountMinor, 0);
    if (sumOf("CREDIT") !== rupeesToMinor(dues[1]) || sumOf("DEBIT") !== rupeesToMinor(dues[2])) {
      balanceChainOk = false;
      warnings.push("Rows do not add up to the statement's payments and purchases");
    }
  }
  return {
    parserId: "hdfc-credit-card",
    bankCode: "HDFC",
    productLabel: "HDFC credit card",
    accountNumber: lastDigits,
    statementFromEpochMs: fromDate === null ? null : hdfcDateToEpochMs(fromDate),
    statementToEpochMs: toDate === null ? null : hdfcDateToEpochMs(toDate),
    periodLabel: periodMatch !== null && fromDate !== null && toDate !== null
      ? `${periodMatch[1]} → ${periodMatch[2]}`
      : "—",
    balanceChainOk,
    warnings,
    transactions,
    rewards: rewardsFrom(dues, transactions),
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
