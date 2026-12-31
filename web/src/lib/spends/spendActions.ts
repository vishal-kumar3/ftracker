import type { SyncTransaction } from "../api/types";
import { newerThan } from "../api/parity/common";
import { editTransaction, restoreTransaction, type TransactionEdit } from "../api/parity/spends";
import { deleteTransaction, putAnnotations, putCategory, SyncApiError, type Session } from "../api/syncClient";
import { describeError, ledger } from "../store/ledger.svelte";
import { normalizeTags } from "../transactions/tags";

export type CategoryPlan = { id: string; categoryId: string | null };
export type TagPlan = { id: string; tags: string[] };
export type DeletedSpend = { id: string; deletedAtEpochMs: number };

export type BulkResult = {
  done: number;
  conflicts: number;
  failed: number;
};

export type SaveOutcome =
  | { kind: "saved" }
  | { kind: "conflict" }
  | { kind: "failed"; message: string };

function requireSession(): Session {
  const session: Session | null = ledger.session;
  if (session === null) {
    throw new Error("Not connected to the phone.");
  }
  return session;
}

function currentRow(id: string): SyncTransaction | undefined {
  return ledger.rows.get(id);
}

/** One request per row. A 409 on one row does not stop the others; a 401/429 does. */
async function eachRow<T>(
  ids: readonly string[],
  work: (row: SyncTransaction) => Promise<T>,
  options: { onDone?: (id: string, value: T) => void; includeDeleted?: boolean } = {},
): Promise<BulkResult> {
  const result: BulkResult = { done: 0, conflicts: 0, failed: 0 };
  for (const id of ids) {
    const row: SyncTransaction | undefined = currentRow(id);
    if (row === undefined || (row.deletedAtEpochMs !== null && options.includeDeleted !== true)) {
      result.failed += 1;
      continue;
    }
    try {
      const value: T = await work(row);
      options.onDone?.(id, value);
      result.done += 1;
    } catch (err) {
      if (err instanceof SyncApiError && (err.status === 401 || err.status === 429)) {
        await ledger.refresh();
        throw err;
      }
      if (err instanceof SyncApiError && err.status === 409) {
        result.conflicts += 1;
      } else {
        result.failed += 1;
      }
    }
  }
  await ledger.refresh();
  return result;
}

export async function saveSpendEdit(row: SyncTransaction, edit: TransactionEdit): Promise<SaveOutcome> {
  try {
    await editTransaction(requireSession(), row.id, edit);
    await ledger.refresh();
    return { kind: "saved" };
  } catch (err) {
    if (err instanceof SyncApiError && err.status === 409) {
      await ledger.refresh();
      return { kind: "conflict" };
    }
    await ledger.refresh();
    return { kind: "failed", message: describeError(err) };
  }
}

export function applyCategories(plan: readonly CategoryPlan[]): Promise<BulkResult> {
  const session: Session = requireSession();
  const byId: Map<string, string | null> = new Map(plan.map((item) => [item.id, item.categoryId]));
  return eachRow([...byId.keys()], (row) =>
    putCategory(session, row.id, byId.get(row.id) ?? null, newerThan(row.updatedAtEpochMs)),
  );
}

export function applyTags(plan: readonly TagPlan[]): Promise<BulkResult> {
  const session: Session = requireSession();
  const byId: Map<string, string[]> = new Map(plan.map((item) => [item.id, normalizeTags(item.tags)]));
  return eachRow([...byId.keys()], (row) =>
    putAnnotations(session, row.id, row.note ?? null, byId.get(row.id) ?? [], newerThan(row.updatedAtEpochMs)),
  );
}

/** Soft-deletes on the phone at once. Undo is `restoreSpends`, not a timer. */
export async function deleteSpends(ids: readonly string[]): Promise<{ deleted: DeletedSpend[]; result: BulkResult }> {
  const session: Session = requireSession();
  const deleted: DeletedSpend[] = [];
  const result: BulkResult = await eachRow(
    ids,
    (row) => deleteTransaction(session, row.id, newerThan(row.updatedAtEpochMs)),
    { onDone: (id, mutation) => deleted.push({ id, deletedAtEpochMs: mutation.updatedAtEpochMs }) },
  );
  return { deleted, result };
}

export function restoreSpends(items: readonly DeletedSpend[]): Promise<BulkResult> {
  const session: Session = requireSession();
  const byId: Map<string, number> = new Map(items.map((item) => [item.id, item.deletedAtEpochMs]));
  return eachRow(
    [...byId.keys()],
    (row) => restoreTransaction(session, row.id, newerThan(byId.get(row.id) ?? row.updatedAtEpochMs)),
    { includeDeleted: true },
  );
}

/** Copy for the toast after a bulk change. Silent when everything went through. */
export function bulkMessage(verb: string, result: BulkResult): string | null {
  const total: number = result.done + result.conflicts + result.failed;
  if (result.conflicts > 0) {
    return "Changed on your phone. Showing the phone's version.";
  }
  if (result.failed > 0) {
    return `${verb} ${result.done} of ${total}. ${result.failed} not saved. Nothing else changed.`;
  }
  return total === 1 ? `${verb}.` : `${verb} ${total} spends.`;
}
