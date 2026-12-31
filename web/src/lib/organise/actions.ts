import * as payees from "../api/parity/payees";
import { putCategories, SyncApiError, type Session } from "../api/syncClient";
import type { SyncCounterparty, SyncLedgerCategory } from "../api/types";
import { describeError, ledger } from "../store/ledger.svelte";
import { categoryReplaceBody, type CategoryChange } from "./categoryEdits";

/** Reverses one payee change; the phone accepts it as a new write, so it is safe to call once. */
export type UndoAction = () => Promise<void>;

function requireSession(): Session {
  const session: Session | null = ledger.session;
  if (session === null) {
    throw new Error("Connect Sync Mode to make changes.");
  }
  return session;
}

/** Runs one phone write, then reloads the ledger so the lists match the phone. A 409 means the phone changed first. */
async function write<T>(work: (session: Session) => Promise<T>): Promise<T> {
  const session: Session = requireSession();
  try {
    const value: T = await work(session);
    await ledger.refresh();
    return value;
  } catch (error) {
    if (error instanceof SyncApiError && error.status === 409) {
      await ledger.refresh();
      throw new Error("This changed on your phone a moment ago. Refreshed; check it and try again.");
    }
    throw new Error(describeError(error));
  }
}

export function actionMessage(error: unknown): string {
  return error instanceof Error ? error.message : "Something went wrong";
}

export function saveCategories(current: readonly SyncLedgerCategory[], change: CategoryChange): Promise<void> {
  const body = categoryReplaceBody(current, change);
  if ("error" in body) {
    return Promise.reject(new Error(body.error));
  }
  return write(async (session: Session): Promise<void> => {
    await putCategories(session, body);
  });
}

export function renamePayee(payee: SyncCounterparty, name: string): Promise<UndoAction> {
  return write(async (session: Session): Promise<UndoAction> => {
    const result: payees.Rename = await payees.renamePayee(
      session,
      payee.id,
      name.trim(),
      payee.updatedAtEpochMs,
    );
    return async (): Promise<void> => {
      await write(async (retry: Session): Promise<void> => {
        await payees.undoRenamePayee(retry, payee.id, result.previousName, result.updatedAtEpochMs);
      });
    };
  });
}

export function joinPayee(from: SyncCounterparty, intoId: string): Promise<UndoAction> {
  return write(async (session: Session): Promise<UndoAction> => {
    const undo: payees.MergeUndo = await payees.mergePayee(session, from.id, intoId, from.updatedAtEpochMs);
    return async (): Promise<void> => {
      await write(async (retry: Session): Promise<void> => {
        await payees.undoMergePayee(retry, undo);
      });
    };
  });
}

export function splitPayee(
  payee: SyncCounterparty,
  identifierIds: string[],
  newName: string,
): Promise<UndoAction> {
  return write(async (session: Session): Promise<UndoAction> => {
    const undo: payees.SplitUndo = await payees.splitPayee(
      session,
      payee.id,
      identifierIds,
      newName.trim(),
      payee.updatedAtEpochMs,
    );
    return async (): Promise<void> => {
      await write(async (retry: Session): Promise<void> => {
        await payees.undoSplitPayee(retry, undo);
      });
    };
  });
}

export function linkUpi(
  payee: Pick<SyncCounterparty, "id" | "updatedAtEpochMs">,
  vpa: string,
  applyToPast: boolean,
): Promise<number> {
  return write(async (session: Session): Promise<number> => {
    const result: { linked: number } = await payees.linkPayeeVpa(
      session,
      payee.id,
      vpa.trim(),
      applyToPast,
      payee.updatedAtEpochMs,
    );
    return result.linked;
  });
}

/** `identifierIds: null` forgets every identifier. Undo restores exactly the ids that were forgotten. */
export function forgetIdentifiers(
  payee: SyncCounterparty,
  identifierIds: string[] | null,
): Promise<UndoAction> {
  return write(async (session: Session): Promise<UndoAction> => {
    const forgotten: { identifierIds: string[] } = await payees.forgetIdentifiers(
      session,
      payee.id,
      identifierIds,
      payee.updatedAtEpochMs,
    );
    return async (): Promise<void> => {
      await write(async (retry: Session): Promise<void> => {
        await payees.restoreIdentifiers(retry, payee.id, forgotten.identifierIds);
      });
    };
  });
}

export function setPayeeDefaultCategory(payee: SyncCounterparty, categoryId: string): Promise<string> {
  return write(async (session: Session): Promise<string> => {
    const result: { categoryId: string } = await payees.setPayeeCategory(
      session,
      payee.id,
      categoryId,
      payee.updatedAtEpochMs,
    );
    return result.categoryId;
  });
}

export function setPayeeAutoFile(payee: SyncCounterparty, isAllowed: boolean): Promise<void> {
  return write(async (session: Session): Promise<void> => {
    await payees.setPayeeAutoFile(session, payee.id, isAllowed, payee.updatedAtEpochMs);
  });
}

/** "This is me": the UPI ID belongs to the user's own bank account. */
export function linkOwnUpi(accountId: string, vpa: string, applyToPast: boolean): Promise<number> {
  return write(async (session: Session): Promise<number> => {
    return (await payees.linkOwnVpa(session, accountId, vpa.trim(), applyToPast)).linked;
  });
}

export function createPayee(name: string, kind: "PERSON" | "MERCHANT"): Promise<string> {
  return write(async (session: Session): Promise<string> => {
    const created: { id: string } = await payees.createPayee(session, name.trim(), kind);
    return created.id;
  });
}
