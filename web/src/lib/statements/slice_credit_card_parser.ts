import { dayMonthYearToDdMmYyyy, hdfcDateToEpochMs, rupeesToMinor } from "./hdfc_credit_card_parser";
import type { ParsedBankStatement, ParsedStatementTxn, StatementRewardsSummary } from "./types";

type Section = "spends" | "refunds" | "cashback" | null;

const AMOUNT = String.raw`₹\s?([0-9,]+(?:\.\d{1,2})?)`;
const CARD_DIGITS = /^\s*(?:[Xx*•]{4}\s+){3}(\d{4})\s*$/m;
const PERIOD = /^\s*(\d{1,2})\s+([A-Za-z]{3})\s*-\s*(\d{1,2})\s+([A-Za-z]{3})\s*$/m;
/** First row line: optional avatar initial, name, amount. */
const NAME_AMOUNT = new RegExp(String.raw`^\s*(.+?)\s+${AMOUNT}\s*$`);
/** Second row line: optional avatar initial, `12 Nov '26`, optional `• UPI`. */
const ROW_DATE = /^\s*(?:[A-Z]\s+)?(\d{1,2})\s+([A-Za-z]{3})\s+['’](\d{2})(?:\s+•\s+(\S+))?\s*$/;
/** pdf.js can put the round avatar initial on a line of its own between name and date. */
const LONE_INITIAL = /^\s*[A-Z]\s*$/;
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

/** Drop an avatar initial joined to the name ("S Sample cafe"); it repeats the name's first letter. */
function withoutAvatar(name: string): string {
  const avatar: RegExpMatchArray | null = name.match(/^([A-Z]) (\S)/);
  return avatar !== null && avatar[2].toUpperCase() === avatar[1] ? name.slice(2) : name;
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
    const dateLine: string | undefined = lines
      .slice(index + 1)
      .find((line: string) => line.trim() !== "" && !LONE_INITIAL.test(line));
    const date: RegExpMatchArray | null = dateLine?.match(ROW_DATE) ?? null;
    if (head === null || date === null) {
      continue;
    }
    const displayDate: string | null = dayMonthYearToDdMmYyyy(date[1], date[2], `20${date[3]}`);
    const amountMinor: number = rupeesToMinor(head[2]);
    if (displayDate === null || amountMinor <= 0) {
      continue;
    }
    const name: string = withoutAvatar(head[1].replace(/\s*…$/, "").replace(/\s+/g, " ").trim());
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
 * Period lines carry no year. Pick the end year (the latest row's year, or one either side) whose
 * end date is closest to the latest row: a late cashback a few days after the end keeps the year,
 * a December row in a cycle ending in January moves it on, and a January row in a December cycle
 * moves it back. The start is a year earlier when the cycle crosses a new year.
 */
function periodDates(
  period: RegExpMatchArray,
  transactions: readonly ParsedStatementTxn[]
): { from: string; to: string } | null {
  const latest: ParsedStatementTxn = transactions.reduce((a: ParsedStatementTxn, b: ParsedStatementTxn) =>
    b.occurredAtEpochMs > a.occurredAtEpochMs ? b : a
  );
  const latestYear: number = Number(latest.displayDate.slice(6));
  const fromProbe: string | null = dayMonthYearToDdMmYyyy(period[1], period[2], String(latestYear));
  const toProbe: string | null = dayMonthYearToDdMmYyyy(period[3], period[4], String(latestYear));
  if (fromProbe === null || toProbe === null) {
    return null;
  }
  const crossesYear: boolean = Number(fromProbe.slice(3, 5)) > Number(toProbe.slice(3, 5));
  const distanceMs = (year: number): number =>
    Math.abs(hdfcDateToEpochMs(`${toProbe.slice(0, 6)}${year}`) - latest.occurredAtEpochMs);
  const endYear: number = [latestYear - 1, latestYear + 1].reduce(
    (best: number, year: number): number => (distanceMs(year) < distanceMs(best) ? year : best),
    latestYear
  );
  const to: string = `${toProbe.slice(0, 6)}${endYear}`;
  const from: string = `${fromProbe.slice(0, 6)}${crossesYear ? endYear - 1 : endYear}`;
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
  const printedCashbackMinor: number | null = summaryMinor(text, "Cashback");
  const cashbackRowsMinor: number = sumMinor(transactions, "Cashback · ");
  // Fall back to the rows when the summary omits the line but cashback rows exist.
  const cashbackMinor: number | null =
    printedCashbackMinor ?? (cashbackRowsMinor > 0 ? cashbackRowsMinor : null);
  // Row totals must match the printed summary; a mismatch means a row was missed or misread.
  const checks: Array<[string, number | null, string]> = [
    ["Spends", spendsMinor, "Spend · "],
    ["Refunds & repayments", refundsMinor, "Refund or repayment · "],
    ["Cashback", printedCashbackMinor, "Cashback · "],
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
