import {
  addAccountIdentifier,
  fetchAccountIdentifiers,
  mergeCard,
  removeAccountIdentifier,
  restoreAccountIdentifier,
  restoreRewardEntry,
  saveAccountDetails,
  setOwnAccount,
  setUtilizationTarget,
  type AccountDetails,
  type AccountIdentifier,
} from "../api/parity/accounts";
import {
  markStatementPaid,
  recordPayment,
  reopenStatement,
  restorePayment,
  type HandPayment,
  type ParityStatement,
  type PreviousPayment,
} from "../api/parity/bills";
import { deleteRewardEntry, SyncApiError, type Session } from "../api/syncClient";
import type { SyncAccount, SyncRewardEntry, SyncStatement } from "../api/types";
import { ledger } from "../store/ledger.svelte";
import { newerThan } from "../api/parity/common";

const ERROR_TEXT: Readonly<Record<string, string>> = {
  identity_conflict: "Another card already uses this bank and these digits.",
  credit_limit_required: "Add a credit limit above ₹0 for a credit card.",
  merge_unavailable: "The phone can't merge these two cards.",
  statement_overlap: "Both cards have a statement for the same period, so they can't be merged.",
  unknown_hand_payment: "That payment is no longer on the phone. Refresh and try again.",
};

function errorCodeOf(err: SyncApiError): string | null {
  const body: unknown = err.body;
  if (typeof body === "object" && body !== null && "error" in body) {
    const code: unknown = (body as { error: unknown }).error;
    return typeof code === "string" ? code : null;
  }
  return null;
}

/**
 * Runs one write against the phone. Stale (409) writes are never retried over the phone's copy:
 * the view reloads and the user checks again. Auth failures go through refresh(), which ends the session.
 */
export async function runAccountWrite<T>(run: (session: Session) => Promise<T>): Promise<T | null> {
  const session: Session | null = ledger.session;
  if (session === null) {
    ledger.showToast({ message: "Not connected to the phone." });
    return null;
  }
  try {
    const value: T = await run(session);
    await ledger.refresh();
    return value;
  } catch (err: unknown) {
    if (err instanceof SyncApiError && (err.status === 401 || err.status === 429)) {
      await ledger.refresh();
      return null;
    }
    if (err instanceof SyncApiError && err.status === 409) {
      await ledger.refresh();
      ledger.showToast({
        message: "This changed on your phone. We loaded the latest, so check it and try again.",
      });
      return null;
    }
    const code: string | null = err instanceof SyncApiError ? errorCodeOf(err) : null;
    const text: string =
      (code !== null ? ERROR_TEXT[code] : undefined) ??
      (err instanceof Error ? err.message : "Could not save. Try again.");
    ledger.showToast({ message: text });
    return null;
  }
}

/** Full edit: name, bank, digits, kind, limit, bill day, usage target, archive and approval. */
export async function saveAccount(
  account: SyncAccount,
  details: Omit<AccountDetails, "updatedAtEpochMs">,
  message: string,
  undo?: { label: string; run: () => void },
): Promise<boolean> {
  const saved: boolean | null = await runAccountWrite(async (session) => {
    await saveAccountDetails(session, account.id, {
      ...details,
      updatedAtEpochMs: newerThan(account.updatedAtEpochMs),
    });
    ledger.showToast({ message, actionLabel: undo?.label, onAction: undo?.run });
    return true;
  });
  return saved === true;
}

export async function mergeAccountInto(source: SyncAccount, targetId: string): Promise<boolean> {
  const merged: boolean | null = await runAccountWrite(async (session) => {
    await mergeCard(session, source.id, targetId, newerThan(source.updatedAtEpochMs));
    ledger.showToast({ message: "Cards merged" });
    return true;
  });
  return merged === true;
}

export async function setOwnAccountFlag(account: SyncAccount, isOwn: boolean): Promise<boolean> {
  return (
    (await runAccountWrite(async (session) => {
      await setOwnAccount(session, account.id, isOwn, newerThan(account.updatedAtEpochMs));
      return true;
    })) === true
  );
}

export async function setUsageTargetPercent(account: SyncAccount, percent: number): Promise<boolean> {
  return (
    (await runAccountWrite(async (session) => {
      await setUtilizationTarget(session, account.id, percent, newerThan(account.updatedAtEpochMs));
      return true;
    })) === true
  );
}

/** Adds an extra bank + digits the issuer uses for this card. Returns the refreshed list. */
export function addExtraIdentifier(account: SyncAccount, bankCode: string, digits: string): Promise<AccountIdentifier[] | null> {
  return runAccountWrite(async (session) => (await addAccountIdentifier(session, account.id, bankCode, digits)).items);
}

export async function removeExtraIdentifier(account: SyncAccount, identifier: AccountIdentifier): Promise<boolean> {
  return (
    (await runAccountWrite(async (session) => {
      await removeAccountIdentifier(session, account.id, identifier.id, newerThan(identifier.updatedAtEpochMs));
      ledger.showToast({
        message: `Removed ${identifier.bankCode} ••${identifier.digits}`,
        actionLabel: "Undo",
        onAction: () => {
          void runAccountWrite((s) => restoreAccountIdentifier(s, account.id, identifier.id));
        },
      });
      return true;
    })) === true
  );
}

/** A read: does not refresh the ledger, so views may reload when the ledger does. */
export async function loadExtraIdentifiers(accountId: string): Promise<AccountIdentifier[] | null> {
  const session: Session | null = ledger.session;
  if (session === null) {
    return null;
  }
  try {
    return (await fetchAccountIdentifiers(session, accountId)).items;
  } catch {
    return null;
  }
}

export async function recordPartPayment(statement: SyncStatement, amountMinor: number): Promise<boolean> {
  return (
    (await runAccountWrite(async (session) => {
      const result = await recordPayment(session, statement.id, amountMinor, newerThan(statement.updatedAtEpochMs));
      ledger.showToast({
        message: "Payment recorded. This only notes it here; it does not pay the bank.",
        actionLabel: "Undo",
        onAction: () => void undoPayment(statement.id, result.previous),
      });
      return true;
    })) === true
  );
}

export async function markBillPaid(statement: SyncStatement): Promise<boolean> {
  return (
    (await runAccountWrite(async (session) => {
      const result = await markStatementPaid(session, statement.id, newerThan(statement.updatedAtEpochMs));
      ledger.showToast({
        message: "Marked as paid here. This does not pay the bank.",
        actionLabel: "Undo",
        onAction: () => void undoPayment(statement.id, result.previous),
      });
      return true;
    })) === true
  );
}

/** Undo of a payment action: puts the statement back as it was before that action. */
async function undoPayment(statementId: string, previous: PreviousPayment): Promise<void> {
  await runAccountWrite(async (session) => {
    const current: SyncStatement | undefined = ledger.statements.get(statementId);
    await restorePayment(session, statementId, previous, newerThan(current?.updatedAtEpochMs ?? 0));
  });
}

/**
 * Clears this bill's payments on the phone. Undo replays the part payments that were there, since
 * the phone keeps no copy of the cleared rows.
 */
export async function reopenBill(statement: ParityStatement): Promise<boolean> {
  const replay: HandPayment[] = statement.handPayments ?? [];
  return (
    (await runAccountWrite(async (session) => {
      await reopenStatement(session, statement.id, newerThan(statement.updatedAtEpochMs));
      ledger.showToast({
        message: "Bill marked unpaid. Its part payments were removed.",
        actionLabel: replay.length > 0 ? "Undo" : undefined,
        onAction:
          replay.length > 0
            ? () => {
                void replayPayments(statement.id, replay);
              }
            : undefined,
      });
      return true;
    })) === true
  );
}

async function replayPayments(statementId: string, payments: readonly HandPayment[]): Promise<void> {
  await runAccountWrite(async (session) => {
    for (const payment of payments) {
      const current: SyncStatement | undefined = ledger.statements.get(statementId);
      await recordPayment(session, statementId, payment.amountMinor, newerThan(current?.updatedAtEpochMs ?? 0));
    }
    ledger.showToast({ message: "Part payments restored" });
  });
}

export async function deletePointsEntry(entry: SyncRewardEntry): Promise<boolean> {
  return (
    (await runAccountWrite(async (session) => {
      await deleteRewardEntry(session, entry.id);
      ledger.showToast({
        message: "Points entry deleted",
        actionLabel: "Undo",
        onAction: () => void runAccountWrite((s) => restoreRewardEntry(s, entry.id)),
      });
      return true;
    })) === true
  );
}
