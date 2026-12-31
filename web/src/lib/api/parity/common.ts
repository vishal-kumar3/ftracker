import { SyncApiError } from "../syncClient";

export { send } from "../syncClient";

export type Mutation = { id: string; updatedAtEpochMs: number };

/** A 422 the UI can branch on (`error` is a stable code such as `credit_limit_required`). */
export type Rejection = { error: string; accountId: string | null; periodEndEpochMs: number | null };

export function rejectionOf(failure: unknown): Rejection | null {
  return failure instanceof SyncApiError && failure.status === 422 ? (failure.body as Rejection) : null;
}
