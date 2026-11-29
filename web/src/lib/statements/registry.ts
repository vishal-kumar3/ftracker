import { tryParseHdfcCreditCardStatement } from "./hdfc_credit_card_parser";
import { tryParseSliceCreditCardStatement } from "./slice_credit_card_parser";
import {
  accountLastDigits,
  parseSbiSavingsStatementText,
  sbiDateToEpochMs,
  sbiPeriodDateToEpochMs,
  type SbiParseResult,
} from "./sbi_savings_parser";
import type { ParsedBankStatement, StatementRewardsSummary, StatementTextParser } from "./types";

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
    rewards: null,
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

const hdfcCreditCardParser: StatementTextParser = {
  id: "hdfc-credit-card",
  label: "HDFC credit card",
  tryParse: tryParseHdfcCreditCardStatement,
};

const sliceCreditCardParser: StatementTextParser = {
  id: "slice-credit-card",
  label: "slice credit card",
  tryParse: tryParseSliceCreditCardStatement,
};

/** First matching parser wins. Add more bank/CC PDF parsers below. */
export const STATEMENT_TEXT_PARSERS: readonly StatementTextParser[] = [
  hdfcCreditCardParser,
  sliceCreditCardParser,
  sbiSavingsParser,
];

export function parseStatementText(text: string): ParsedBankStatement {
  for (const parser of STATEMENT_TEXT_PARSERS) {
    const parsed: ParsedBankStatement | null = parser.tryParse(text);
    if (parsed !== null) {
      return parsed;
    }
  }
  throw new Error(
    "No supported statement format matched this PDF. Currently: HDFC credit card, slice credit card, SBI savings."
  );
}

export function supportedStatementLabels(): string[] {
  return STATEMENT_TEXT_PARSERS.map((parser: StatementTextParser): string => parser.label);
}

export { accountLastDigits };

/**
 * The rewards to send with an import, or null. The phone saves them only for a credit card and keys them by
 * period end, so a statement imported into a bank account, or one without both period dates, sends none
 * (its rows still import). The Import preview uses the same rule to say whether the figures are saved.
 */
export function rewardsToSave(
  parsed: ParsedBankStatement,
  accountKind: string | null
): StatementRewardsSummary | null {
  if (
    parsed.rewards === null ||
    parsed.statementFromEpochMs === null ||
    parsed.statementToEpochMs === null ||
    accountKind !== "CREDIT_CARD"
  ) {
    return null;
  }
  return parsed.rewards;
}

