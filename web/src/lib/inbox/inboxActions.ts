import { SyncApiError } from "../api/syncClient";
import { rejectionOf, type Rejection } from "../api/parity/common";

export type Outcome<T> =
  | { ok: true; value: T }
  | { ok: false; reason: "limit"; accountId: string }
  /** 409, or a 422 saying the row is no longer in the state we expected: reload and show the phone's version. */
  | { ok: false; reason: "conflict" }
  | { ok: false; reason: "rejected"; code: string }
  | { ok: false; reason: "failed"; message: string };

const REJECTION_COPY: Readonly<Record<string, string>> = {
  not_in_inbox: "That spend is no longer in the Inbox.",
  approve_failed: "Could not approve it. Nothing was changed.",
  credit_limit_rejected: "The card limit was not accepted. Nothing was filed.",
  limit_saved_not_filed: "The limit was saved but the spend was not filed. Try again.",
  discard_failed: "Could not discard it. Nothing was changed.",
  restore_failed: "Could not put it back. Nothing was changed.",
  unapprove_failed: "Could not move it back to the Inbox. Nothing was changed.",
  assign_failed: "Could not set the account. Nothing was changed.",
  edit_failed: "Could not save the edit. Nothing was changed.",
  teach_failed: "Could not teach this alert. Nothing was changed.",
  need_amount_and_direction: "Mark the amount and the direction first.",
  sample_refused: "A sample could not be made from this alert.",
  not_a_duplicate: "This spend is no longer flagged as a possible duplicate.",
  own_account: "That payee belongs to one of your own accounts.",
};

export async function attempt<T>(run: () => Promise<T>): Promise<Outcome<T>> {
  try {
    return { ok: true, value: await run() };
  } catch (err: unknown) {
    return failureOf(err);
  }
}

export function failureOf(err: unknown): Outcome<never> {
  if (err instanceof SyncApiError && err.status === 409) {
    return { ok: false, reason: "conflict" };
  }
  const rejection: Rejection | null = rejectionOf(err);
  if (rejection !== null) {
    if (rejection.error === "credit_limit_required" && rejection.accountId !== null) {
      return { ok: false, reason: "limit", accountId: rejection.accountId };
    }
    if (rejection.error.startsWith("not_")) {
      return { ok: false, reason: "conflict" };
    }
    return { ok: false, reason: "rejected", code: rejection.error };
  }
  return { ok: false, reason: "failed", message: messageOf(err) };
}

export function rejectionMessage(code: string): string {
  return REJECTION_COPY[code] ?? "The phone could not do that. Nothing was changed.";
}

export type Failure = Extract<Outcome<never>, { ok: false }>;

/** Plain words for a failed outcome; the caller decides whether to reload. */
export function failureText(failure: Failure): string {
  switch (failure.reason) {
    case "conflict":
      return "Changed on your phone. Showing the phone's version.";
    case "limit":
      return "The card limit was not accepted. Nothing was filed.";
    case "rejected":
      return rejectionMessage(failure.code);
    case "failed":
      return failure.message;
  }
}

export function messageOf(err: unknown): string {
  if (err instanceof SyncApiError) {
    if (err.status === 401) return "PIN rejected. Copy the current PIN from Sync Mode on the phone.";
    if (err.status === 429) return "PIN locked after repeated failures. Wait 30 seconds and try again.";
    return err.message;
  }
  if (err instanceof TypeError) return "Can't reach your phone. Check Sync Mode and the Wi-Fi connection.";
  if (err instanceof Error) return err.message;
  return "Something went wrong.";
}

/** A 401 or 429 means the phone ended the session; the ledger store already knows how to show that. */
export function endsSession(err: unknown): boolean {
  return err instanceof SyncApiError && (err.status === 401 || err.status === 429);
}
