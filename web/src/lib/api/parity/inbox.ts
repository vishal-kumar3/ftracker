import { request, type Session } from "../syncClient";
import { send, type Mutation } from "./common";

export type InboxItem = {
  alertId: string;
  transactionId: string;
  sourcePackage: string;
  /** Bank message as received. */
  title: string;
  text: string;
  postedAtEpochMs: number;
  occurredAtEpochMs: number;
  updatedAtEpochMs: number;
  sourceBankCode: string | null;
  type: "DEBIT" | "CREDIT" | "TRANSFER" | null;
  amountMinor: number | null;
  currencyCode: string | null;
  channel: string | null;
  instrumentType: string | null;
  instrumentLastDigits: string | null;
  merchantName: string | null;
  reference: string | null;
  confidence: number | null;
  confidenceBand: "HIGH" | "MEDIUM" | "LOW" | null;
  parseReasons: string[];
  needsNameConfirmation: boolean;
  isPossibleDuplicate: boolean;
  duplicateOfId: string | null;
  duplicateOfMerchant: string | null;
  duplicateOfAmountMinor: number | null;
  duplicateOfOccurredAtEpochMs: number | null;
  isDuplicateOfReviewed: boolean;
  categoryId: string | null;
  suggestedCategoryId: string | null;
  accountId: string | null;
  accountDisplayName: string | null;
  transferCounterpartyAccountId: string | null;
  /** Approving as-is files it as a transfer to `transferCounterpartyAccountId`. */
  isProposedTransfer: boolean;
  /** An own-account move: approving files it as a transfer. */
  isTransfer: boolean;
  isTimeUnknown: boolean;
  tags: string[];
  note: string | null;
  counterpartyId: string | null;
  payeeVpa: string | null;
  payerVpa: string | null;
  utr: string | null;
  rrn: string | null;
  payeeAccountMask: string | null;
  payerAccountMask: string | null;
  referenceKind: string | null;
  /** Set when approving needs this card's limit first. */
  creditLimitAccountId: string | null;
  /** The card matched no account: offer "Which account?" (`assignInboxAccount`). */
  needsAccountChoice: boolean;
};

export type InboxResponse = { items: InboxItem[]; rankedCategoryIds: string[] };

export type ApprovalPreview = {
  /** `YYYY-MM` */
  month: string;
  monthSpendAfterMinor: number;
  monthSpendDeltaMinor: number;
  categorySpentAfterMinor: number;
  budgetMinor: number | null;
  categoryStreak: number;
};

export type NewAccountFromAlert = { kind: "BANK" | "DEBIT_CARD" | "CREDIT_CARD"; bankCode: string; lastDigits: string };

const path = (id: string, action: string): string => `/api/v1/inbox/${id}/${action}`;

export function fetchInbox(session: Session): Promise<InboxResponse> {
  return request(session, "/api/v1/inbox");
}

export function fetchApprovalPreview(session: Session, id: string, categoryId: string | null): Promise<ApprovalPreview> {
  const query = categoryId ? `?${new URLSearchParams({ categoryId })}` : "";
  return request(session, `${path(id, "preview")}${query}`);
}

/**
 * Also the way to "keep" a possible duplicate. Rejects with `credit_limit_required` (+ `accountId`); retry
 * with `creditLimitMinor`. A null `categoryId` uses the suggestion; transfers are filed as transfers. For bulk
 * approve, call this per row and skip `isTransfer` and `isPossibleDuplicate` rows, as the phone does.
 * To edit and approve, use `editTransaction` from `./spends`.
 */
export function approveInboxItem(
  session: Session,
  id: string,
  body: { categoryId?: string | null; creditLimitMinor?: number; updatedAtEpochMs: number },
): Promise<Mutation> {
  return send(session, "POST", path(id, "approve"), body);
}

/** Discard. Also the "Same spend" answer for a possible duplicate. */
export function discardInboxItem(session: Session, id: string, updatedAtEpochMs: number): Promise<Mutation> {
  return send(session, "POST", path(id, "discard"), { updatedAtEpochMs });
}

/** Undo of `discardInboxItem`. */
export function restoreInboxItem(session: Session, id: string, updatedAtEpochMs: number): Promise<Mutation> {
  return send(session, "POST", path(id, "restore"), { updatedAtEpochMs });
}

/** Moves a reviewed row back to the Inbox (also the undo of an approval). */
export function unapproveTransaction(session: Session, id: string, updatedAtEpochMs: number): Promise<Mutation> {
  return send(session, "POST", path(id, "unapprove"), { updatedAtEpochMs });
}

/** Clears the duplicate flag; keep `duplicateOfId` for undo. */
export function markNotDuplicate(
  session: Session,
  id: string,
  updatedAtEpochMs: number,
): Promise<Mutation & { duplicateOfId: string }> {
  return send(session, "POST", path(id, "not-duplicate"), { updatedAtEpochMs });
}

export function restoreDuplicateFlag(
  session: Session,
  id: string,
  duplicateOfId: string,
  updatedAtEpochMs: number,
): Promise<Mutation> {
  return send(session, "POST", path(id, "duplicate-restore"), { duplicateOfId, updatedAtEpochMs });
}

/** Send `accountId` or `newAccount`, not both. A new account always remembers the alert's digits. */
export function assignInboxAccount(
  session: Session,
  id: string,
  body: { accountId?: string; newAccount?: NewAccountFromAlert; rememberAlias?: boolean; updatedAtEpochMs: number },
): Promise<Mutation> {
  return send(session, "POST", path(id, "account"), body);
}

/** Removes every Inbox alert, unreadable ones included. Not undoable: confirm first. */
export function clearInbox(session: Session): Promise<{ cleared: number }> {
  return send(session, "POST", "/api/v1/inbox/clear");
}
