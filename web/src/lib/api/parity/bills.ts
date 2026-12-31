import type { Session } from "../syncClient";
import type { SyncStatement } from "../types";
import { send, type Mutation } from "./common";

export type HandPayment = { id: string; amountMinor: number; recordedAtEpochMs: number; matchedMinor: number };

/** Statements from the existing GET also carry these; absent on older APKs. */
export type ParityStatement = SyncStatement & { linkedMinor?: number; handPayments?: HandPayment[] };

/** What a statement held before a payment action; hand it to `restorePayment` to undo. */
export type PreviousPayment = {
  paidMinor: number;
  status: "OPEN" | "PARTIAL" | "OVERDUE" | "PAID";
  updatedAtEpochMs: number;
  handPaymentId: string | null;
};

export type PaymentResult = Mutation & { previous: PreviousPayment };

const base = (id: string): string => `/api/v1/statements/${id}`;

/** A part payment made outside the app, 1..outstanding. */
export function recordPayment(
  session: Session,
  id: string,
  amountMinor: number,
  updatedAtEpochMs: number,
): Promise<PaymentResult> {
  return send(session, "POST", `${base(id)}/record-payment`, { amountMinor, updatedAtEpochMs });
}

/** Updates the local statement only; it pays no bank. */
export function markStatementPaid(session: Session, id: string, updatedAtEpochMs: number): Promise<PaymentResult> {
  return send(session, "POST", `${base(id)}/mark-paid`, { updatedAtEpochMs });
}

/** Drops hand-recorded payments, falling back to what detected repayments cover. */
export function reopenStatement(session: Session, id: string, updatedAtEpochMs: number): Promise<Mutation> {
  return send(session, "POST", `${base(id)}/reopen`, { updatedAtEpochMs });
}

export function restorePayment(
  session: Session,
  id: string,
  previous: PreviousPayment,
  updatedAtEpochMs: number,
): Promise<Mutation> {
  return send(session, "POST", `${base(id)}/restore-payment`, { previous, updatedAtEpochMs });
}
