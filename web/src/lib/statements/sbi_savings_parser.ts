export type SbiParsedHeader = {
  bankCode: "SBI";
  accountNumber: string;
  ifsc: string | null;
  statementFrom: string;
  statementTo: string;
  clearBalanceMinor: number | null;
  currencyCode: "INR";
};

export type SbiParsedTxn = {
  txnDate: string;
  valueDate: string;
  descriptionRaw: string;
  txnClass: string | null;
  debitMinor: number | null;
  creditMinor: number | null;
  balanceMinor: number;
  type: "DEBIT" | "CREDIT";
  amountMinor: number;
  channel: "UPI" | "NEFT" | "IMPS" | "OTHER";
  reference: string | null;
  merchantName: string | null;
};

export type SbiParseResult = {
  header: SbiParsedHeader;
  transactions: SbiParsedTxn[];
  balanceChainOk: boolean;
  warnings: string[];
};

const TXN_START =
  /^(\d{2}\/\d{2}\/\d{4})\s+(\d{2}\/\d{2}\/\d{4})\s+(.+)$/;
const AMOUNT_TOKEN = String.raw`(-|\d{1,3}(?:,\d{3})*\.\d{2})`;
const BALANCE_TOKEN = String.raw`(\d{1,3}(?:,\d{3})*\.\d{2})`;
/** Description + Ref/Cheque + Debit + Credit + Balance. */
const AMOUNTS_WITH_DESC = new RegExp(
  `^(.+?)\\s+${AMOUNT_TOKEN}\\s+${AMOUNT_TOKEN}\\s+${AMOUNT_TOKEN}\\s+${BALANCE_TOKEN}\\s*$`
);
/** Amounts only (pdf.js sometimes parks the description on the next line). */
const AMOUNTS_ONLY_4 = new RegExp(
  `^${AMOUNT_TOKEN}\\s+${AMOUNT_TOKEN}\\s+${AMOUNT_TOKEN}\\s+${BALANCE_TOKEN}\\s*$`
);
const AMOUNTS_WITH_DESC_3 = new RegExp(
  `^(.+?)\\s+${AMOUNT_TOKEN}\\s+${AMOUNT_TOKEN}\\s+${BALANCE_TOKEN}\\s*$`
);
const AMOUNTS_ONLY_3 = new RegExp(
  `^${AMOUNT_TOKEN}\\s+${AMOUNT_TOKEN}\\s+${BALANCE_TOKEN}\\s*$`
);
const UPI_LINE = /UPI\/(DR|CR|ONRF)\/(\d+)\/(.*)/i;
const TXN_CLASS = /^(WDL\s*TFR|CEMTEX\s+DEP|BY\s+TRANSFER|TO\s+TRANSFER|CASH\s+DEP|CHQ\s+DEP|ATM\s+WDL|NEFT|IMPS|RTGS)\b/i;

function parseAmountToken(token: string): number | null {
  if (token === "-") {
    return null;
  }
  const major: number = Number(token.replace(/,/g, ""));
  if (!Number.isFinite(major)) {
    return null;
  }
  return Math.round(major * 100);
}

type AmountFields = {
  description: string;
  debitMinor: number | null;
  creditMinor: number | null;
  balanceMinor: number;
};

function parseAmountsTail(rest: string): AmountFields | null {
  const withDesc: RegExpMatchArray | null = rest.match(AMOUNTS_WITH_DESC);
  if (withDesc !== null) {
    const balanceMinor: number | null = parseAmountToken(withDesc[5]);
    if (balanceMinor === null) {
      return null;
    }
    return {
      description: withDesc[1].trim(),
      debitMinor: parseAmountToken(withDesc[3]),
      creditMinor: parseAmountToken(withDesc[4]),
      balanceMinor,
    };
  }
  const only4: RegExpMatchArray | null = rest.match(AMOUNTS_ONLY_4);
  if (only4 !== null) {
    const balanceMinor: number | null = parseAmountToken(only4[4]);
    if (balanceMinor === null) {
      return null;
    }
    return {
      description: "",
      debitMinor: parseAmountToken(only4[2]),
      creditMinor: parseAmountToken(only4[3]),
      balanceMinor,
    };
  }
  const withDesc3: RegExpMatchArray | null = rest.match(AMOUNTS_WITH_DESC_3);
  if (withDesc3 !== null) {
    const balanceMinor: number | null = parseAmountToken(withDesc3[4]);
    if (balanceMinor === null) {
      return null;
    }
    return {
      description: withDesc3[1].trim(),
      debitMinor: parseAmountToken(withDesc3[2]),
      creditMinor: parseAmountToken(withDesc3[3]),
      balanceMinor,
    };
  }
  const only3: RegExpMatchArray | null = rest.match(AMOUNTS_ONLY_3);
  if (only3 === null) {
    return null;
  }
  const balanceMinor: number | null = parseAmountToken(only3[3]);
  if (balanceMinor === null) {
    return null;
  }
  return {
    description: "",
    debitMinor: parseAmountToken(only3[1]),
    creditMinor: parseAmountToken(only3[2]),
    balanceMinor,
  };
}

function parseClearBalance(raw: string): number | null {
  const match: RegExpMatchArray | null = raw.match(/([\d,]+\.\d{2})\s*(CR|DR)?/i);
  if (match === null) {
    return null;
  }
  const minor: number | null = parseAmountToken(match[1]);
  if (minor === null) {
    return null;
  }
  return (match[2] ?? "CR").toUpperCase() === "DR" ? -minor : minor;
}

function detectChannel(descriptionRaw: string): SbiParsedTxn["channel"] {
  const upper: string = descriptionRaw.toUpperCase();
  if (upper.includes("UPI/")) {
    return "UPI";
  }
  if (upper.includes("NEFT")) {
    return "NEFT";
  }
  if (upper.includes("IMPS")) {
    return "IMPS";
  }
  return "OTHER";
}

function enrichUpi(descriptionRaw: string): {
  reference: string | null;
  merchantName: string | null;
} {
  const match: RegExpMatchArray | null = descriptionRaw.match(UPI_LINE);
  if (match === null) {
    return { reference: null, merchantName: null };
  }
  const reference: string = match[2];
  const rest: string = match[3].replace(/\s+/g, "");
  const firstSegment: string = rest.split("/")[0]?.replace(/[^A-Za-z0-9 ._-]/g, "").trim() ?? "";
  const merchantName: string | null =
    firstSegment.length >= 2 && !/^\d+$/.test(firstSegment) ? firstSegment : null;
  return { reference, merchantName };
}

function parseHeader(fullText: string): SbiParsedHeader {
  const accountMatch: RegExpMatchArray | null = fullText.match(
    /Account\s*Number\s*[:=]\s*(\d{9,18})/i
  );
  const ifscMatch: RegExpMatchArray | null = fullText.match(
    /IFSC\s*Code\s*[:=]\s*([A-Z]{4}0[A-Z0-9]{6})/i
  );
  const periodMatch: RegExpMatchArray | null = fullText.match(
    /Statement\s+From\s*[:=]\s*(\d{2}-\d{2}-\d{4})\s+to\s+(\d{2}-\d{2}-\d{4})/i
  );
  const clearMatch: RegExpMatchArray | null = fullText.match(
    /Clear\s+Balance\s*[:=]\s*([^\n]+)/i
  );
  if (accountMatch === null) {
    throw new Error("SBI statement: Account Number not found");
  }
  if (periodMatch === null) {
    throw new Error("SBI statement: Statement From/To not found");
  }
  return {
    bankCode: "SBI",
    accountNumber: accountMatch[1],
    ifsc: ifscMatch?.[1] ?? null,
    statementFrom: periodMatch[1],
    statementTo: periodMatch[2],
    clearBalanceMinor: clearMatch ? parseClearBalance(clearMatch[1]) : null,
    currencyCode: "INR",
  };
}

type DraftTxn = {
  txnDate: string;
  valueDate: string;
  txnClass: string | null;
  descriptionLines: string[];
  debitMinor: number | null;
  creditMinor: number | null;
  balanceMinor: number;
};

function finalizeTxn(draft: DraftTxn): SbiParsedTxn {
  const descriptionRaw: string = draft.descriptionLines
    .map((line: string) => line.trim())
    .filter((line: string) => line.length > 0)
    .join("\n");
  const debitMinor: number | null = draft.debitMinor;
  const creditMinor: number | null = draft.creditMinor;
  if (debitMinor === null && creditMinor === null) {
    throw new Error(`SBI statement: missing debit/credit on ${draft.txnDate}`);
  }
  if (debitMinor !== null && creditMinor !== null) {
    throw new Error(`SBI statement: both debit and credit on ${draft.txnDate}`);
  }
  const type: "DEBIT" | "CREDIT" = debitMinor !== null ? "DEBIT" : "CREDIT";
  const amountMinor: number = debitMinor ?? creditMinor ?? 0;
  const upi = enrichUpi(descriptionRaw);
  return {
    txnDate: draft.txnDate,
    valueDate: draft.valueDate,
    descriptionRaw,
    txnClass: draft.txnClass,
    debitMinor,
    creditMinor,
    balanceMinor: draft.balanceMinor,
    type,
    amountMinor,
    channel: detectChannel(descriptionRaw),
    reference: upi.reference,
    merchantName: upi.merchantName,
  };
}

function verifyBalanceChain(transactions: SbiParsedTxn[]): boolean {
  if (transactions.length <= 1) {
    return true;
  }
  for (let i = 1; i < transactions.length; i++) {
    const prev: SbiParsedTxn = transactions[i - 1];
    const curr: SbiParsedTxn = transactions[i];
    const debit: number = curr.debitMinor ?? 0;
    const credit: number = curr.creditMinor ?? 0;
    const expected: number = prev.balanceMinor - debit + credit;
    if (Math.abs(expected - curr.balanceMinor) > 1) {
      return false;
    }
  }
  return true;
}

export function parseSbiSavingsStatementText(fullText: string): SbiParseResult {
  const warnings: string[] = [];
  const header: SbiParsedHeader = parseHeader(fullText);
  if (!/State\s+Bank\s+of\s+India/i.test(fullText) && !/STATEMENT\s+OF\s+ACCOUNT/i.test(fullText)) {
    warnings.push("Statement does not look like an SBI savings account PDF");
  }
  const lines: string[] = fullText.split(/\r?\n/);
  const drafts: DraftTxn[] = [];
  let pendingClass: string | null = null;
  let current: DraftTxn | null = null;
  for (const rawLine of lines) {
    const line: string = rawLine.trim();
    if (line.length === 0 || /^Page\s+no\./i.test(line) || /^Welcome:/i.test(line)) {
      continue;
    }
    if (/^Balance$/i.test(line)) {
      continue;
    }
    const classMatch: RegExpMatchArray | null = line.match(TXN_CLASS);
    if (classMatch !== null && !TXN_START.test(line)) {
      pendingClass = classMatch[1].replace(/\s+/g, " ").toUpperCase();
      continue;
    }
    const startMatch: RegExpMatchArray | null = line.match(TXN_START);
    if (startMatch !== null) {
      const amounts: AmountFields | null = parseAmountsTail(startMatch[3]);
      if (amounts === null) {
        warnings.push(`Could not parse amounts on ${startMatch[1]}`);
        pendingClass = null;
        continue;
      }
      if (current !== null) {
        drafts.push(current);
      }
      current = {
        txnDate: startMatch[1],
        valueDate: startMatch[2],
        txnClass: pendingClass,
        descriptionLines: amounts.description.length > 0 ? [amounts.description] : [],
        debitMinor: amounts.debitMinor,
        creditMinor: amounts.creditMinor,
        balanceMinor: amounts.balanceMinor,
      };
      pendingClass = null;
      continue;
    }
    if (current !== null) {
      current.descriptionLines.push(line);
    }
  }
  if (current !== null) {
    drafts.push(current);
  }
  const transactions: SbiParsedTxn[] = drafts.map((draft: DraftTxn) => finalizeTxn(draft));
  if (transactions.length === 0) {
    throw new Error("SBI statement: no transactions found");
  }
  const balanceChainOk: boolean = verifyBalanceChain(transactions);
  if (!balanceChainOk) {
    warnings.push("Running balance chain does not reconcile between consecutive rows");
  }
  return {
    header,
    transactions,
    balanceChainOk,
    warnings,
  };
}

/** Parse DD/MM/YYYY as IST noon epoch ms. */
export function sbiDateToEpochMs(dateSlash: string): number {
  const parts: string[] = dateSlash.split("/");
  if (parts.length !== 3) {
    throw new Error(`Invalid SBI date: ${dateSlash}`);
  }
  const day: number = Number(parts[0]);
  const month: number = Number(parts[1]);
  const year: number = Number(parts[2]);
  return Date.UTC(year, month - 1, day, 6, 30, 0, 0);
}

/** Parse DD-MM-YYYY as IST noon epoch ms. */
export function sbiPeriodDateToEpochMs(dateDash: string): number {
  return sbiDateToEpochMs(dateDash.replace(/-/g, "/"));
}

export function accountLastDigits(accountNumber: string, length = 4): string {
  const digits: string = accountNumber.replace(/\D/g, "");
  return digits.slice(-length);
}
