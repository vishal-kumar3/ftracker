import { request, type Session } from "../syncClient";
import { send, type Mutation } from "./common";

export type Payee = {
  id: string;
  displayName: string;
  kind: string;
  updatedAtEpochMs: number;
  categoryId: string | null;
  isAutoApproveAllowed: boolean;
  /** False for the user's own accounts: edit routes reject with `own_account`. */
  canEdit: boolean;
  similarCount: number;
};

export type UnlinkedVpa = { vpa: string; alertCount: number; lastSeenAtEpochMs: number; merchantName: string | null };

export type MergeUndo = {
  fromId: string;
  intoId: string;
  identifierIds: string[];
  transactionIds: string[];
  didOptOutTarget: boolean;
};

export type SplitUndo = { originalId: string; splitId: string; identifierIds: string[] };

export type Rename = Mutation & { previousName: string };

export function fetchPayee(session: Session, id: string): Promise<Payee> {
  return request(session, `/api/v1/payees/${id}`);
}

export function fetchUnlinkedVpas(session: Session): Promise<{ items: UnlinkedVpa[] }> {
  return request(session, "/api/v1/payees/unlinked-vpas");
}

/** How many past rows a UPI ID appears on, and the name they were seen as. */
export function previewVpa(session: Session, vpa: string): Promise<{ pastCount: number; seenAs: string | null }> {
  return request(session, `/api/v1/payees/vpa-preview?${new URLSearchParams({ vpa })}`);
}

export function createPayee(session: Session, displayName: string, kind: "PERSON" | "MERCHANT"): Promise<{ id: string }> {
  return send(session, "POST", "/api/v1/payees", { displayName, kind });
}

export function renamePayee(session: Session, id: string, name: string, updatedAtEpochMs: number): Promise<Rename> {
  return send(session, "PUT", `/api/v1/payees/${id}/name`, { name, updatedAtEpochMs });
}

/** Pass the `previousName` returned by `renamePayee`. */
export function undoRenamePayee(session: Session, id: string, name: string, updatedAtEpochMs: number): Promise<Rename> {
  return send(session, "POST", `/api/v1/payees/${id}/name/undo`, { name, updatedAtEpochMs });
}

export function mergePayee(session: Session, id: string, intoId: string, updatedAtEpochMs: number): Promise<MergeUndo> {
  return send(session, "POST", `/api/v1/payees/${id}/merge`, { intoId, updatedAtEpochMs });
}

export function undoMergePayee(session: Session, undo: MergeUndo): Promise<null> {
  return send(session, "POST", "/api/v1/payees/merge/undo", undo);
}

/** Moves the chosen identifiers to a new payee. */
export function splitPayee(
  session: Session,
  id: string,
  identifierIds: string[],
  newName: string,
  updatedAtEpochMs: number,
): Promise<SplitUndo> {
  return send(session, "POST", `/api/v1/payees/${id}/split`, { identifierIds, newName, updatedAtEpochMs });
}

export function undoSplitPayee(session: Session, undo: SplitUndo): Promise<null> {
  return send(session, "POST", "/api/v1/payees/split/undo", undo);
}

export function linkPayeeVpa(
  session: Session,
  id: string,
  vpa: string,
  applyToPast: boolean,
  updatedAtEpochMs: number,
): Promise<{ linked: number }> {
  return send(session, "POST", `/api/v1/payees/${id}/vpa`, { vpa, applyToPast, updatedAtEpochMs });
}

/** "This is me": the UPI ID belongs to the user's own bank account or debit card. */
export function linkOwnVpa(
  session: Session,
  accountId: string,
  vpa: string,
  applyToPast: boolean,
): Promise<{ linked: number }> {
  return send(session, "POST", "/api/v1/payees/link-own-vpa", { accountId, vpa, applyToPast });
}

/** `identifierIds: null` forgets the whole payee. Keep the returned ids for undo. */
export function forgetIdentifiers(
  session: Session,
  id: string,
  identifierIds: string[] | null,
  updatedAtEpochMs: number,
): Promise<{ identifierIds: string[] }> {
  return send(session, "POST", `/api/v1/payees/${id}/identifiers/forget`, { identifierIds, updatedAtEpochMs });
}

export function restoreIdentifiers(session: Session, id: string, identifierIds: string[]): Promise<{ identifierIds: string[] }> {
  return send(session, "POST", `/api/v1/payees/${id}/identifiers/restore`, { identifierIds });
}

export function setPayeeAutoFile(session: Session, id: string, isAllowed: boolean, updatedAtEpochMs: number): Promise<Mutation> {
  return send(session, "PUT", `/api/v1/payees/${id}/auto-file`, { isAllowed, updatedAtEpochMs });
}

/**
 * Same as the phone: once a payee has a category rule this does not replace it, so show the returned
 * `categoryId`. Change an existing rule through the rules API.
 */
export function setPayeeCategory(
  session: Session,
  id: string,
  categoryId: string,
  updatedAtEpochMs: number,
): Promise<{ categoryId: string; updatedAtEpochMs: number }> {
  return send(session, "PUT", `/api/v1/payees/${id}/default-category`, { categoryId, updatedAtEpochMs });
}

export function applyPayeeToSimilar(session: Session, id: string): Promise<{ applied: number }> {
  return send(session, "POST", `/api/v1/payees/${id}/apply-to-similar`);
}
