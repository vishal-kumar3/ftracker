import type { AccountDetails } from "../api/parity/accounts";
import type { SyncAccount } from "../api/types";
import { parseRupeesToMinor } from "../format/parseAmount";

export type AccountKindChoice = AccountDetails["kind"];

export type AccountFormInput = {
  displayName: string;
  bankCode: string;
  kind: AccountKindChoice;
  lastDigits: string;
  creditLimitText: string;
  statementDayText: string;
  /** Blank keeps the stored target; "0" turns the usage cue off. */
  utilizationText: string;
  isArchived: boolean;
  isApproved: boolean;
  /** Carried over from the stored account so a save never clears them. */
  rewardBaseBps: number | null;
  colorHex: string | null;
};

export type AccountFormField = "displayName" | "bankCode" | "lastDigits" | "creditLimit" | "statementDay" | "utilization";

export type AccountFormResult = {
  details: Omit<AccountDetails, "updatedAtEpochMs"> | null;
  errors: Partial<Record<AccountFormField, string>>;
};

const DIGITS: RegExp = /^[0-9]{3,6}$/;

/** Field rules follow the phone's account editor (`PUT /accounts/{id}/details`). */
export function validateAccountForm(input: AccountFormInput): AccountFormResult {
  const errors: Partial<Record<AccountFormField, string>> = {};
  const displayName: string = input.displayName.trim();
  const bankCode: string = input.bankCode.trim().toUpperCase();
  const lastDigits: string = input.lastDigits.trim();
  const isCard: boolean = input.kind === "CREDIT_CARD";

  if (displayName.length === 0 || displayName.length > 80) {
    errors.displayName = "Enter a name up to 80 characters.";
  }
  if (bankCode.length === 0 || bankCode.length > 32) {
    errors.bankCode = "Enter the bank or card company.";
  }
  if (!DIGITS.test(lastDigits)) {
    errors.lastDigits = "Enter 3 to 6 digits.";
  }

  let creditLimitMinor: number | null = null;
  if (isCard) {
    const limitText: string = input.creditLimitText.trim();
    creditLimitMinor = limitText === "" ? null : parseRupeesToMinor(limitText);
    if (creditLimitMinor === null) {
      errors.creditLimit = "Add a credit limit above ₹0 for a credit card.";
    }
  }

  let statementDay: number | null = null;
  const dayText: string = input.statementDayText.trim();
  if (isCard && dayText !== "") {
    const day: number = Number(dayText);
    if (!Number.isInteger(day) || day < 1 || day > 31) {
      errors.statementDay = "Enter a day from 1 to 31.";
    } else {
      statementDay = day;
    }
  }

  let utilizationTargetPercent: number | null = null;
  const utilizationText: string = input.utilizationText.trim();
  if (isCard && utilizationText !== "") {
    const percent: number = Number(utilizationText);
    if (!Number.isInteger(percent) || percent < 0 || percent > 100) {
      errors.utilization = "Enter a percent from 0 to 100. 0 turns it off.";
    } else {
      utilizationTargetPercent = percent;
    }
  }

  if (Object.keys(errors).length > 0) {
    return { details: null, errors };
  }
  return {
    details: {
      displayName,
      kind: input.kind,
      bankCode,
      lastDigits,
      creditLimitMinor,
      rewardBaseBps: input.rewardBaseBps,
      isArchived: input.isArchived,
      isApproved: input.isApproved,
      statementDay,
      colorHex: input.colorHex,
      utilizationTargetPercent,
    },
    errors,
  };
}

/** The stored account as a details payload, e.g. to put it back after an edit (Undo). */
export function detailsFromAccount(account: SyncAccount, usageTargetPercent: number | null = null): Omit<AccountDetails, "updatedAtEpochMs"> {
  return {
    displayName: account.displayName,
    kind: account.kind as AccountKindChoice,
    bankCode: account.bankCode ?? "",
    lastDigits: account.lastDigits ?? "",
    creditLimitMinor: account.creditLimitMinor,
    rewardBaseBps: account.rewardBaseBps,
    isArchived: account.isArchived,
    isApproved: account.isApproved,
    statementDay: account.statementDay ?? null,
    colorHex: account.colorHex,
    utilizationTargetPercent: usageTargetPercent,
  };
}
