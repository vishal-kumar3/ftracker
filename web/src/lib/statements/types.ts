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
};

export type StatementTextParser = {
  id: string;
  label: string;
  /** Return null when this parser does not recognize the PDF text. */
  tryParse: (text: string) => ParsedBankStatement | null;
};
