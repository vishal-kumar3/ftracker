import type { SbiParsedTxn, SbiParseResult } from "./sbi_savings_parser";

export type ExpectedTxn = {
  txnDate: string;
  type: "DEBIT" | "CREDIT";
  amountMinor: number;
  balanceMinor: number;
  reference: string | null;
};

/** Ground truth for statement_examples/SBI_SAVING_ACCOUNT/92858180205.pdf */
export const SBI_92858180205_EXPECTED: ExpectedTxn[] = [
  { txnDate: "01/04/2026", type: "DEBIT", amountMinor: 99680, balanceMinor: 464668, reference: "609125741166" },
  { txnDate: "01/04/2026", type: "DEBIT", amountMinor: 7000, balanceMinor: 457668, reference: "609133069207" },
  { txnDate: "01/04/2026", type: "DEBIT", amountMinor: 46000, balanceMinor: 411668, reference: "609133213650" },
  { txnDate: "01/04/2026", type: "DEBIT", amountMinor: 8000, balanceMinor: 403668, reference: "609136659435" },
  { txnDate: "02/04/2026", type: "DEBIT", amountMinor: 1000, balanceMinor: 402668, reference: "609246950199" },
  { txnDate: "02/04/2026", type: "CREDIT", amountMinor: 109900, balanceMinor: 512568, reference: "747008974789" },
  { txnDate: "02/04/2026", type: "DEBIT", amountMinor: 34194, balanceMinor: 478374, reference: "202005940321" },
  { txnDate: "02/04/2026", type: "DEBIT", amountMinor: 6900, balanceMinor: 471474, reference: "609251973316" },
  { txnDate: "03/04/2026", type: "DEBIT", amountMinor: 13900, balanceMinor: 457574, reference: "609363895855" },
  { txnDate: "03/04/2026", type: "DEBIT", amountMinor: 4000, balanceMinor: 453574, reference: "609363938925" },
  { txnDate: "04/04/2026", type: "DEBIT", amountMinor: 10600, balanceMinor: 442974, reference: "609470411161" },
  { txnDate: "04/04/2026", type: "DEBIT", amountMinor: 52400, balanceMinor: 390574, reference: "609473956493" },
  { txnDate: "04/04/2026", type: "DEBIT", amountMinor: 17300, balanceMinor: 373274, reference: "609476771196" },
  { txnDate: "04/04/2026", type: "DEBIT", amountMinor: 13000, balanceMinor: 360274, reference: "609477957485" },
  { txnDate: "05/04/2026", type: "DEBIT", amountMinor: 100000, balanceMinor: 260274, reference: "609581566092" },
  { txnDate: "05/04/2026", type: "DEBIT", amountMinor: 27000, balanceMinor: 233274, reference: "609589988636" },
];

export type AccuracyReport = {
  expectedCount: number;
  parsedCount: number;
  matchedCount: number;
  accuracyPercent: number;
  balanceChainOk: boolean;
  headerOk: boolean;
  missing: ExpectedTxn[];
  extras: SbiParsedTxn[];
};

function txnKey(txn: { txnDate: string; amountMinor: number; balanceMinor: number; reference: string | null }): string {
  return `${txn.txnDate}|${txn.amountMinor}|${txn.balanceMinor}|${txn.reference ?? ""}`;
}

function isTxnMatch(expected: ExpectedTxn, actual: SbiParsedTxn): boolean {
  return (
    actual.txnDate === expected.txnDate &&
    actual.type === expected.type &&
    actual.amountMinor === expected.amountMinor &&
    actual.balanceMinor === expected.balanceMinor &&
    actual.reference === expected.reference
  );
}

export function scoreSbiParseAccuracy(
  result: SbiParseResult,
  expected: ExpectedTxn[] = SBI_92858180205_EXPECTED
): AccuracyReport {
  const unused: SbiParsedTxn[] = [...result.transactions];
  const missing: ExpectedTxn[] = [];
  let matchedCount = 0;
  for (const exp of expected) {
    const index: number = unused.findIndex((txn: SbiParsedTxn) => isTxnMatch(exp, txn));
    if (index < 0) {
      missing.push(exp);
      continue;
    }
    matchedCount += 1;
    unused.splice(index, 1);
  }
  const headerOk: boolean =
    result.header.accountNumber === "41524092684" &&
    result.header.statementFrom === "01-04-2026" &&
    result.header.statementTo === "17-07-2026" &&
    result.header.clearBalanceMinor === 1068164;
  const accuracyPercent: number =
    expected.length === 0 ? 100 : Math.round((matchedCount / expected.length) * 10000) / 100;
  return {
    expectedCount: expected.length,
    parsedCount: result.transactions.length,
    matchedCount,
    accuracyPercent,
    balanceChainOk: result.balanceChainOk,
    headerOk,
    missing,
    extras: unused,
  };
}

/** Exposed for debugging mismatched rows in tests. */
export function debugTxnKeys(transactions: SbiParsedTxn[]): string[] {
  return transactions.map((txn: SbiParsedTxn) => txnKey(txn));
}
