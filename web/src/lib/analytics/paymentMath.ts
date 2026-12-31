import type { SyncStatement } from "../api/types";

/** What is still owed on a bill: total minus what the phone already counts as paid. */
export function outstandingMinor(statement: Pick<SyncStatement, "totalDueMinor" | "paidMinor">): number {
  return Math.max(0, statement.totalDueMinor - statement.paidMinor);
}

/** A part payment must be a whole amount from ₹0.01 up to what is still owed. Null when valid. */
export function partPaymentError(amountMinor: number | null, outstanding: number): string | null {
  if (amountMinor === null || !Number.isInteger(amountMinor) || amountMinor <= 0) {
    return "Enter an amount above ₹0.";
  }
  if (amountMinor > outstanding) {
    return "That is more than is still owed on this bill.";
  }
  return null;
}

export function statusLabel(status: string): string {
  return status.replaceAll("_", " ").toLowerCase();
}
