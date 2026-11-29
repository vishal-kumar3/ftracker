import { dayMonthYearToDdMmYyyy, hdfcDateToEpochMs, rupeesToMinor } from "./hdfc_credit_card_parser";
import type { ParsedBankStatement, ParsedStatementTxn, StatementRewardsSummary } from "./types";

type Section = "spends" | "refunds" | "cashback" | null;

const AMOUNT = String.raw`₹\s?([0-9,]+(?:\.\d{1,2})?)`;
const CARD_DIGITS = /^\s*(?:[Xx*•]{4}\s+){3}(\d{4})\s*$/m;
const PERIOD = /^\s*(\d{1,2})\s+([A-Za-z]{3})\s*-\s*(\d{1,2})\s+([A-Za-z]{3})\s*$/m;
/** First row line: optional avatar initial, name, amount. */
const NAME_AMOUNT = new RegExp(String.raw`^\s*(.+?)\s+${AMOUNT}\s*$`);
/** Second row line: optional avatar initial, `12 Nov '26`, optional `• UPI`. */
const ROW_DATE = /^\s*(?:[A-Z]\s+)?(\d{1,2})\s+([A-Za-z]{3})\s+'(\d{2})(?:\s+•\s+(\S+))?\s*$/;
const MONIES = /\bmonies\s+Earned\s+([0-9,]+)\b/i;

function summaryMinor(text: string, label: string): number | null {
  const match: RegExpMatchArray | null = text.match(
    new RegExp(String.raw`^\s*${label}\s+${AMOUNT}\s*$`, "im")
  );
  return match === null ? null : rupeesToMinor(match[1]);
}

function sectionOf(line: string): Section | "end" | undefined {
  switch (line.trim().toLowerCase()) {
    case "spends":
      return "spends";
    case "refunds & repayments":
      return "refunds";
    case "cashback":
      return "cashback";
    case "statement summary":
    case "gst details":
    case "monies":
    case "glossary":
      return "end";
    default:
      return undefined;
  }
}

function looksLikeSliceCreditCard(text: string): boolean {
  // The monies section is optional (a cycle may earn none), so detection never relies on it.
  return (
    /^\s*Credit card statement\s*$/im.test(text) &&
    /^\s*Statement summary\s*$/im.test(text) &&
    CARD_DIGITS.test(text)
  );
}

function sumMinor(transactions: readonly ParsedStatementTxn[], prefix: string): number {
  return transactions
    .filter((txn: ParsedStatementTxn): boolean => txn.descriptionRaw.startsWith(prefix))
    .reduce((total: number, txn: ParsedStatementTxn): number => total + txn.amountMinor, 0);
}

function parseRows(lines: readonly string[]): ParsedStatementTxn[] {
  const transactions: ParsedStatementTxn[] = [];
  let section: Section = null;
  for (let index = 0; index < lines.length; index++) {
    const next: Section | "end" | undefined = sectionOf(lines[index]);
    if (next !== undefined) {
      section = next === "end" ? null : next;
      continue;
    }
    if (section === null) {
      continue;
    }
    const head: RegExpMatchArray | null = lines[index].match(NAME_AMOUNT);
    const dateLine: string | undefined = lines.slice(index + 1).find((line: string) => line.trim() !== "");
    const date: RegExpMatchArray | null = dateLine?.match(ROW_DATE) ?? null;
    if (head === null || date === null) {
      continue;
    }
    const displayDate: string | null = dayMonthYearToDdMmYyyy(date[1], date[2], `20${date[3]}`);
    const amountMinor: number = rupeesToMinor(head[2]);
    if (displayDate === null || amountMinor <= 0) {
      continue;
    }
    const name: string = head[1].replace(/^[A-Z]\s{2,}/, "").replace(/\s*…$/, "").replace(/\s+/g, " ").trim();
    const label: string = section === "spends" ? "Spend" : section === "refunds" ? "Refund or repayment" : "Cashback";
    transactions.push({
      occurredAtEpochMs: hdfcDateToEpochMs(displayDate),
      displayDate,
      type: section === "spends" ? "DEBIT" : "CREDIT",
      amountMinor,
      channel: (date[4] ?? "").toUpperCase() === "UPI" ? "UPI" : "CARD",
      instrumentType: "CREDIT_CARD",
      merchantName: section === "spends" ? name.slice(0, 48) || null : null,
      reference: null,
      availableBalanceMinor: null,
      descriptionRaw: `${label} · ${name}`,
    });
  }
  return transactions;
}

/**
 * Period lines carry no year. Take it from the latest row, move the end a year on when that row
 * falls after it (a December row in a cycle ending in January), and step the start back across
 * a new year.
 */
function periodDates(
  period: RegExpMatchArray,
  transactions: readonly ParsedStatementTxn[]
): { from: string; to: string } | null {
  const latest: ParsedStatementTxn = transactions.reduce((a: ParsedStatementTxn, b: ParsedStatementTxn) =>
    b.occurredAtEpochMs > a.occurredAtEpochMs ? b : a
  );
  const latestYear: number = Number(latest.displayDate.slice(6));
  const toLatestYear: string | null = dayMonthYearToDdMmYyyy(period[3], period[4], String(latestYear));
  if (toLatestYear === null) {
    return null;
  }
  const endYear: number = hdfcDateToEpochMs(toLatestYear) < latest.occurredAtEpochMs ? latestYear + 1 : latestYear;
  const to: string | null = dayMonthYearToDdMmYyyy(period[3], period[4], String(endYear));
  const fromSameYear: string | null = dayMonthYearToDdMmYyyy(period[1], period[2], String(endYear));
  if (to === null || fromSameYear === null) {
    return null;
  }
  const crossesYear: boolean = Number(fromSameYear.slice(3, 5)) > Number(to.slice(3, 5));
  const from: string = crossesYear ? `${fromSameYear.slice(0, 6)}${endYear - 1}` : fromSameYear;
  return { from, to };
}

export function parseSliceCreditCardStatementText(text: string): ParsedBankStatement {
  const cardMatch: RegExpMatchArray | null = text.match(CARD_DIGITS);
  if (!looksLikeSliceCreditCard(text) || cardMatch === null) {
    throw new Error("Not a slice credit card statement");
  }
  const transactions: ParsedStatementTxn[] = parseRows(text.split(/\r?\n/));
  if (transactions.length === 0) {
    throw new Error("slice statement: no transaction rows found");
  }
  const warnings: string[] = [];
  const periodMatch: RegExpMatchArray | null = text.match(PERIOD);
  const period: { from: string; to: string } | null =
    periodMatch === null ? null : periodDates(periodMatch, transactions);
  if (period === null) {
    warnings.push("Statement period not found");
  }
  const spendsMinor: number | null = summaryMinor(text, "Spends");
  const refundsMinor: number | null = summaryMinor(text, "Refunds & repayments");
  const cashbackMinor: number | null = summaryMinor(text, "Cashback");
  // Row totals must match the printed summary; a mismatch means a row was missed or misread.
  const checks: Array<[string, number | null, string]> = [
    ["Spends", spendsMinor, "Spend · "],
    ["Refunds & repayments", refundsMinor, "Refund or repayment · "],
    ["Cashback", cashbackMinor, "Cashback · "],
  ];
  let balanceChainOk: boolean = true;
  for (const [label, printed, prefix] of checks) {
    if (printed !== null && printed !== sumMinor(transactions, prefix)) {
      balanceChainOk = false;
      warnings.push(`${label} rows do not add up to the statement summary`);
    }
  }
  const gstMatches: RegExpMatchArray[] = [...text.matchAll(new RegExp(String.raw`^\s*(?:IGST|CGST|SGST)\s+${AMOUNT}\s*$`, "gim"))];
  const monies: RegExpMatchArray | null = text.match(MONIES);
  const rewards: StatementRewardsSummary = {
    cashbackMinor,
    pointsEarned: monies === null ? null : Number(monies[1].replace(/,/g, "")),
    pointsLabel: monies === null ? null : "monies",
    interestMinor: summaryMinor(text, "Interest"),
    // ponytail: the summary prints only Surcharge; a late or flat fee line would be added here
    // once a redacted statement shows how slice prints it.
    feesMinor: summaryMinor(text, "Surcharge"),
    gstMinor: gstMatches.length === 0
      ? null
      : gstMatches.reduce((total: number, match: RegExpMatchArray): number => total + rupeesToMinor(match[1]), 0),
  };
  return {
    parserId: "slice-credit-card",
    bankCode: "SLICE",
    productLabel: "slice credit card",
    accountNumber: cardMatch[1],
    statementFromEpochMs: period === null ? null : hdfcDateToEpochMs(period.from),
    statementToEpochMs: period === null ? null : hdfcDateToEpochMs(period.to),
    periodLabel: period === null ? "—" : `${period.from} → ${period.to}`,
    balanceChainOk,
    warnings,
    transactions,
    rewards,
  };
}

export function tryParseSliceCreditCardStatement(text: string): ParsedBankStatement | null {
  if (!looksLikeSliceCreditCard(text)) {
    return null;
  }
  try {
    return parseSliceCreditCardStatementText(text);
  } catch {
    return null;
  }
}
