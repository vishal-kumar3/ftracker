import { request, SyncApiError, type Session } from "../syncClient";

export type Mutation = { id: string; updatedAtEpochMs: number };

/** A 422 the UI can branch on (`error` is a stable code such as `credit_limit_required`). */
export type Rejection = { error: string; accountId: string | null; periodEndEpochMs: number | null };

export function rejectionOf(failure: unknown): Rejection | null {
  return failure instanceof SyncApiError && failure.status === 422 ? (failure.body as Rejection) : null;
}

/**
 * The `updatedAtEpochMs` to send with a change: the phone only accepts one strictly newer than the row's,
 * so pass the row's current value and a slow browser clock cannot lose the write.
 */
export function newerThan(rowUpdatedAtEpochMs: number): number {
  return Math.max(Date.now(), rowUpdatedAtEpochMs + 1);
}

export function send<T>(session: Session, method: "POST" | "PUT" | "DELETE", path: string, body?: unknown): Promise<T> {
  return request(session, path, { method, body: body === undefined ? undefined : JSON.stringify(body) });
}
