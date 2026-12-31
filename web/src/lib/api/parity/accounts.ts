import { request, type Session } from "../syncClient";
import type { SyncAccount } from "../types";
import { send, type Mutation } from "./common";

/** Accounts from the existing GET also carry this; absent on older APKs. */
export type ParityAccount = SyncAccount & { isOwnAccount?: boolean };

/** The full edit form, including approving a detected account and restoring an archived one. */
export type AccountDetails = {
  displayName: string;
  kind: "CREDIT_CARD" | "DEBIT_CARD" | "BANK" | "WALLET";
  bankCode: string;
  lastDigits: string;
  /** Required above 0 for a credit card. */
  creditLimitMinor: number | null;
  rewardBaseBps: number | null;
  isArchived: boolean;
  isApproved: boolean;
  statementDay: number | null;
  colorHex: string | null;
  /** 0 = off; null keeps the stored value. */
  utilizationTargetPercent: number | null;
  updatedAtEpochMs: number;
};

export type AccountIdentifier = {
  id: string;
  bankCode: string;
  digits: string;
  source: "USER" | "MERGE" | string;
  createdAtEpochMs: number;
  updatedAtEpochMs: number;
};

const base = (id: string): string => `/api/v1/accounts/${id}`;

/** Rejects with `identity_conflict` when bank + digits + kind belong to another account. */
export function saveAccountDetails(session: Session, id: string, details: AccountDetails): Promise<Mutation> {
  return send(session, "PUT", `${base(id)}/details`, details);
}

/**
 * Merges card `id` into `targetId` (not undoable: confirm first). Rejects with `merge_unavailable` or
 * `statement_overlap` (+ `periodEndEpochMs`). Returns the target's revision.
 */
export function mergeCard(session: Session, id: string, targetId: string, updatedAtEpochMs: number): Promise<Mutation> {
  return send(session, "POST", `${base(id)}/merge-into`, { targetId, updatedAtEpochMs });
}

export function fetchAccountIdentifiers(session: Session, id: string): Promise<{ items: AccountIdentifier[] }> {
  return request(session, `${base(id)}/identifiers`);
}

/** Another bank + 3–4 digits that the issuer uses for this account. */
export function addAccountIdentifier(
  session: Session,
  id: string,
  bankCode: string,
  digits: string,
): Promise<{ items: AccountIdentifier[] }> {
  return send(session, "POST", `${base(id)}/identifiers`, { bankCode, digits });
}

export function removeAccountIdentifier(
  session: Session,
  id: string,
  identifierId: string,
  updatedAtEpochMs: number,
): Promise<null> {
  return send(session, "DELETE", `${base(id)}/identifiers/${identifierId}`, { updatedAtEpochMs });
}

/** Undo of `removeAccountIdentifier`. */
export function restoreAccountIdentifier(
  session: Session,
  id: string,
  identifierId: string,
): Promise<{ items: AccountIdentifier[] }> {
  return send(session, "POST", `${base(id)}/identifiers/${identifierId}/restore`);
}

/** False keeps money moved to or from this account counted as spend/income. */
export function setOwnAccount(session: Session, id: string, isOwn: boolean, updatedAtEpochMs: number): Promise<Mutation> {
  return send(session, "PUT", `${base(id)}/own-account`, { isOwn, updatedAtEpochMs });
}

/** 0 turns the usage cue off. */
export function setUtilizationTarget(
  session: Session,
  id: string,
  percent: number,
  updatedAtEpochMs: number,
): Promise<Mutation> {
  return send(session, "PUT", `${base(id)}/utilization-target`, { percent, updatedAtEpochMs });
}

/** Undo of deleting a reward points entry. */
export function restoreRewardEntry(session: Session, entryId: string): Promise<null> {
  return send(session, "POST", `/api/v1/rewards/${entryId}/restore`);
}
