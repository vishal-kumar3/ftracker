import {
  accountLastDigits,
  parseSbiSavingsStatementText,
  sbiDateToEpochMs,
  sbiPeriodDateToEpochMs,
  type SbiParseResult,
} from "./sbi_savings_parser";
import type { ParsedBankStatement, StatementTextParser } from "./types";

function mapSbiSavings(raw: SbiParseResult): ParsedBankStatement {
  return {
    parserId: "sbi-savings",
    bankCode: "SBI",
    productLabel: "SBI savings",
    accountNumber: raw.header.accountNumber,
    statementFromEpochMs: sbiPeriodDateToEpochMs(raw.header.statementFrom),
    statementToEpochMs: sbiPeriodDateToEpochMs(raw.header.statementTo),
    periodLabel: `${raw.header.statementFrom} → ${raw.header.statementTo}`,
    balanceChainOk: raw.balanceChainOk,
    warnings: raw.warnings,
    transactions: raw.transactions.map((txn) => ({
      occurredAtEpochMs: sbiDateToEpochMs(txn.txnDate),
      displayDate: txn.txnDate,
      type: txn.type,
      amountMinor: txn.amountMinor,
      channel: txn.channel === "OTHER" ? "UNKNOWN" : txn.channel,
      instrumentType: "ACCOUNT",
      merchantName: txn.merchantName,
      reference: txn.reference,
      availableBalanceMinor: txn.balanceMinor,
      descriptionRaw: txn.descriptionRaw,
    })),
  };
}

const sbiSavingsParser: StatementTextParser = {
  id: "sbi-savings",
  label: "SBI savings account",
  tryParse: (text: string): ParsedBankStatement | null => {
    const looksLikeSbi: boolean =
      /State\s+Bank\s+of\s+India/i.test(text) || /STATEMENT\s+OF\s+ACCOUNT/i.test(text);
    if (!looksLikeSbi) {
      return null;
    }
    try {
      const raw: SbiParseResult = parseSbiSavingsStatementText(text);
      if (raw.transactions.length === 0 || raw.header.accountNumber.trim() === "") {
        return null;
      }
      return mapSbiSavings(raw);
    } catch {
      return null;
    }
  },
};

/** First matching parser wins. Add credit-card PDF parsers here (HDFC/Axis/…). */
export const STATEMENT_TEXT_PARSERS: readonly StatementTextParser[] = [sbiSavingsParser];

export function parseStatementText(text: string): ParsedBankStatement {
  for (const parser of STATEMENT_TEXT_PARSERS) {
    const parsed: ParsedBankStatement | null = parser.tryParse(text);
    if (parsed !== null) {
      return parsed;
    }
  }
  throw new Error(
    "No supported statement format matched this PDF. Currently: SBI savings. Credit-card PDFs are next."
  );
}

export function supportedStatementLabels(): string[] {
  return STATEMENT_TEXT_PARSERS.map((parser: StatementTextParser): string => parser.label);
}

export { accountLastDigits };
