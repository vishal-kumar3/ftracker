import type { Session } from "../syncClient";
import type { CreateTransactionRequest, SyncTransaction } from "../types";
import { send, type Mutation } from "./common";

/** The whole edit form: send every field. Null `categoryId` / `occurredAtEpochMs` keep the stored value. */
export type TransactionEdit = {
  amountMinor: number;
  merchantName: string | null;
  type: "DEBIT" | "CREDIT" | "TRANSFER";
  channel: string;
  instrumentLastDigits: string | null;
  accountId: string | null;
  /** Only with `type: "TRANSFER"`. */
  transferCounterpartyAccountId: string | null;
  note: string | null;
  /** Include the existing internal tags (refund, own_transfer, ...) you are not changing. */
  tags: string[];
  categoryId: string | null;
  occurredAtEpochMs: number | null;
  rememberAccountDigits?: boolean;
  creditLimitMinor?: number;
  updatedAtEpochMs: number;
};

export type TransactionEditResult = Mutation & {
  counterpartyId: string | null;
  /** When > 0 offer `applyPayeeToSimilar` from `./payees`. */
  similarCount: number;
};

/** Saves and marks reviewed, so this is also Inbox "edit and approve". */
export function editTransaction(session: Session, id: string, edit: TransactionEdit): Promise<TransactionEditResult> {
  return send(session, "PUT", `/api/v1/transactions/${id}`, edit);
}

/** Undo of a ledger delete. */
export function restoreTransaction(session: Session, id: string, updatedAtEpochMs: number): Promise<Mutation> {
  return send(session, "POST", `/api/v1/transactions/${id}/restore`, { updatedAtEpochMs });
}

/** `createTransaction` plus the destination account of an own-account move. */
export function createSpend(
  session: Session,
  body: CreateTransactionRequest & { transferCounterpartyAccountId?: string | null },
): Promise<SyncTransaction> {
  return send(session, "POST", "/api/v1/transactions", body);
}
