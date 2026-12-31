import { request, type Session } from "../syncClient";
import { send } from "./common";

export type TeachSlot = "AMOUNT" | "DIRECTION" | "ACCOUNT" | "PAYEE" | "REF";

/** Character offsets into `UnreadableAlert.teachText`. */
export type TeachSpan = { start: number; end: number; slot: TeachSlot };

export type UnreadableAlert = {
  alertId: string;
  sourcePackage: string;
  title: string;
  text: string;
  postedAtEpochMs: number;
  sourceBankCode: string | null;
  isTeachable: boolean;
  blockedReason: "foreign_amount" | "not_teachable" | null;
  teachText: string | null;
  tokens: { start: number; end: number; text: string }[];
  suggestedAmountIndex: number | null;
  suggestedDirection: "DEBIT" | "CREDIT" | null;
  /** Token that states the direction; absent on older APKs. */
  suggestedDirectionIndex?: number | null;
};

export type TeachResult = {
  /** `credit_limit_required`: finish with `approveInboxItem` and a `creditLimitMinor`. */
  status: "approved" | "saved" | "credit_limit_required";
  transactionId: string | null;
  accountId: string | null;
};

export function fetchUnreadableAlerts(session: Session): Promise<{ items: UnreadableAlert[] }> {
  return request(session, "/api/v1/alerts");
}

/** AMOUNT and DIRECTION spans are required. `approve: false` only saves the format. */
export function teachAlert(session: Session, alertId: string, spans: TeachSpan[], approve = true): Promise<TeachResult> {
  return send(session, "POST", `/api/v1/alerts/${alertId}/teach`, { spans, approve });
}

/** A synthetic (no real data) sample of the taught format, safe to share. */
export function teachSample(session: Session, alertId: string, spans: TeachSpan[]): Promise<{ sample: string }> {
  return send(session, "POST", `/api/v1/alerts/${alertId}/sample`, { spans });
}

export function dismissAlert(session: Session, alertId: string): Promise<null> {
  return send(session, "POST", `/api/v1/alerts/${alertId}/dismiss`);
}

/** Undo of `dismissAlert`. */
export function restoreAlert(session: Session, alertId: string): Promise<null> {
  return send(session, "POST", `/api/v1/alerts/${alertId}/restore`);
}

export function reparseAlerts(session: Session): Promise<{ reparsed: number }> {
  return send(session, "POST", "/api/v1/alerts/reparse");
}
