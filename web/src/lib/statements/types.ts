/** Shared shape for browser-side bank statement parsers (Import page). */

export type ParsedStatementTxn = {
  occurredAtEpochMs: number;
  displayDate: string;
  type: "DEBIT" | "CREDIT";
  amountMinor: number;
  channel: string;
  instrumentType: "ACCOUNT" | "CREDIT_CARD";
  merchantName: string | null;
  reference: string | null;
  availableBalanceMinor: number | null;
  descriptionRaw: string;
};

/**
 * Card rewards and charges printed on one statement. A field is null when this
 * statement format does not print it (unknown), never 0 for "missing".
 */
export type StatementRewardsSummary = {
  /** Cashback credited this cycle, net of cashback reversals. */
  cashbackMinor: number | null;
  /** Issuer points earned this cycle (whole points). */
  pointsEarned: number | null;
  /** What the issuer calls its points ("monies"), when it names them. */
  pointsLabel: string | null;
  interestMinor: number | null;
  /** Fees and surcharges, excluding interest and GST. */
  feesMinor: number | null;
  gstMinor: number | null;
};

export type ParsedBankStatement = {
  parserId: string;
  bankCode: string;
  productLabel: string;
  accountNumber: string;
  statementFromEpochMs: number | null;
  statementToEpochMs: number | null;
  periodLabel: string;
  transactions: ParsedStatementTxn[];
  balanceChainOk: boolean;
  warnings: string[];
  /** Credit-card statements only; null for bank accounts. */
  rewards: StatementRewardsSummary | null;
};

export type StatementTextParser = {
  id: string;
  label: string;
  /** Return null when this parser does not recognize the PDF text. */
  tryParse: (text: string) => ParsedBankStatement | null;
};
