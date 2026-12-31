import type {
  AccountCreateRequest,
  StatementImportRequest,
  StatementImportResponse,
  SyncAccount,
  SyncAccountsPage,
  SyncBudgetsReplaceBody,
  SyncBudgetsResponse,
  SyncCursor,
  SyncCategoriesReplaceBody,
  SyncCategoriesResponse,
  SyncLedgerCategory,
  SyncRulesReplaceBody,
  SyncRulesResponse,
  SyncMutation,
  SyncPage,
  SyncStatement,
  SyncStatementsPage,
  SyncTransaction,
  CreateTransactionRequest,
  RewardEntryCreateRequest,
  SyncRewardEntriesResponse,
  SyncStatementSummariesResponse,
  SyncStatementSummary,
  SyncRewardEntry,
  SyncCounterparty,
  SyncCounterpartiesPage,
} from "./types";

export type Session = {
  baseUrl: string;
  pin: string;
};

export class SyncApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
    readonly body?: unknown
  ) {
    super(message);
    this.name = "SyncApiError";
  }
}

export async function request<T>(session: Session, path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers);
  headers.set("Authorization", `Bearer ${session.pin}`);
  if (init.body !== undefined && !headers.has("Content-Type")) {
    headers.set("Content-Type", "application/json");
  }
  const res: Response = await fetch(`${session.baseUrl.replace(/\/$/, "")}${path}`, {
    ...init,
    headers,
  });
  const text: string = await res.text();
  const data: unknown = text ? JSON.parse(text) : null;
  if (!res.ok) {
    const errorBody = data as { error?: string } | null;
    let message: string = errorBody?.error || res.statusText;
    if (res.status === 404 && path.startsWith("/api/v1/imports/statements")) {
      message =
        "Import API not found on phone — rebuild/reinstall the app and restart Sync Mode";
    }
    throw new SyncApiError(message, res.status, data);
  }
  return data as T;
}

/**
 * One write. A top-level `updatedAtEpochMs` in `body` is the version of the row the caller read: it goes as
 * `expectedUpdatedAtEpochMs`, so the phone answers 409 if the row changed since, and the body gets a newer
 * write stamp (the phone also wants that strictly greater, even with a slow browser clock).
 */
export function send<T>(session: Session, method: "POST" | "PUT" | "DELETE", path: string, body?: unknown): Promise<T> {
  const read: unknown = (body as { updatedAtEpochMs?: unknown } | undefined)?.updatedAtEpochMs;
  if (typeof read !== "number") {
    return request(session, path, { method, body: body === undefined ? undefined : JSON.stringify(body) });
  }
  return request(session, `${path}?expectedUpdatedAtEpochMs=${read}`, {
    method,
    body: JSON.stringify({ ...(body as object), updatedAtEpochMs: Math.max(Date.now(), read + 1) }),
  });
}

export async function getHealth(baseUrl: string): Promise<{ status: string }> {
  const res: Response = await fetch(`${baseUrl.replace(/\/$/, "")}/api/v1/health`);
  if (!res.ok) {
    throw new SyncApiError(res.statusText, res.status);
  }
  return res.json() as Promise<{ status: string }>;
}

export function fetchTransactionsPage(
  session: Session,
  cursor: SyncCursor | null,
  limit = 100
): Promise<SyncPage> {
  const query = new URLSearchParams({
    afterUpdatedAtEpochMs: String(cursor?.updatedAtEpochMs ?? 0),
    afterId: cursor?.id ?? "",
    limit: String(limit),
  });
  return request(session, `/api/v1/transactions?${query}`);
}

export async function pullAllTransactions(session: Session): Promise<SyncTransaction[]> {
  const byId = new Map<string, SyncTransaction>();
  let cursor: SyncCursor | null = null;
  for (;;) {
    const page: SyncPage = await fetchTransactionsPage(session, cursor, 500);
    for (const item of page.items) {
      byId.set(item.id, item);
    }
    if (page.nextCursor === null) {
      break;
    }
    cursor = page.nextCursor;
  }
  return [...byId.values()];
}

export function createTransaction(
  session: Session,
  body: CreateTransactionRequest
): Promise<SyncTransaction> {
  return request(session, "/api/v1/transactions", {
    method: "POST",
    body: JSON.stringify(body),
  });
}

export function fetchCounterpartiesPage(
  session: Session,
  cursor: SyncCursor | null,
  limit = 100
): Promise<SyncCounterpartiesPage> {
  const query = new URLSearchParams({
    afterUpdatedAtEpochMs: String(cursor?.updatedAtEpochMs ?? 0),
    afterId: cursor?.id ?? "",
    limit: String(limit),
  });
  return request(session, `/api/v1/counterparties?${query}`);
}

export async function pullAllCounterparties(session: Session): Promise<SyncCounterparty[]> {
  const byId = new Map<string, SyncCounterparty>();
  let cursor: SyncCursor | null = null;
  for (;;) {
    const page: SyncCounterpartiesPage = await fetchCounterpartiesPage(session, cursor, 500);
    for (const item of page.items) byId.set(item.id, item);
    if (page.nextCursor === null) break;
    cursor = page.nextCursor;
  }
  return [...byId.values()];
}

export function fetchAccountsPage(
  session: Session,
  cursor: SyncCursor | null,
  limit = 100
): Promise<SyncAccountsPage> {
  const query = new URLSearchParams({
    afterUpdatedAtEpochMs: String(cursor?.updatedAtEpochMs ?? 0),
    afterId: cursor?.id ?? "",
    limit: String(limit),
  });
  return request(session, `/api/v1/accounts?${query}`);
}

export async function pullAllAccounts(session: Session): Promise<SyncAccount[]> {
  const byId = new Map<string, SyncAccount>();
  let cursor: SyncCursor | null = null;
  for (;;) {
    const page: SyncAccountsPage = await fetchAccountsPage(session, cursor, 500);
    for (const item of page.items) {
      byId.set(item.id, item);
    }
    if (page.nextCursor === null) {
      break;
    }
    cursor = page.nextCursor;
  }
  return [...byId.values()];
}

export function fetchStatementsPage(
  session: Session,
  cursor: SyncCursor | null,
  limit = 100
): Promise<SyncStatementsPage> {
  const query = new URLSearchParams({
    afterUpdatedAtEpochMs: String(cursor?.updatedAtEpochMs ?? 0),
    afterId: cursor?.id ?? "",
    limit: String(limit),
  });
  return request(session, `/api/v1/statements?${query}`);
}

export async function pullAllStatements(session: Session): Promise<SyncStatement[]> {
  const byId = new Map<string, SyncStatement>();
  let cursor: SyncCursor | null = null;
  for (;;) {
    const page: SyncStatementsPage = await fetchStatementsPage(session, cursor, 500);
    for (const item of page.items) {
      byId.set(item.id, item);
    }
    if (page.nextCursor === null) {
      break;
    }
    cursor = page.nextCursor;
  }
  return [...byId.values()];
}

export function putCategory(
  session: Session,
  id: string,
  categoryId: string | null,
  updatedAtEpochMs: number
): Promise<SyncMutation> {
  return send(session, "PUT", `/api/v1/transactions/${id}/category`, { categoryId, updatedAtEpochMs });
}

export function putAnnotations(
  session: Session,
  id: string,
  note: string | null,
  tags: string[],
  updatedAtEpochMs: number
): Promise<SyncMutation> {
  return send(session, "PUT", `/api/v1/transactions/${id}/annotations`, { note, tags, updatedAtEpochMs });
}

export function deleteTransaction(
  session: Session,
  id: string,
  updatedAtEpochMs: number
): Promise<SyncMutation> {
  return send(session, "DELETE", `/api/v1/transactions/${id}`, { updatedAtEpochMs });
}

export function putAccount(
  session: Session,
  id: string,
  body: {
    displayName: string;
    creditLimitMinor: number | null;
    rewardBaseBps: number | null;
    rewardCategoryJson: string | null;
    colorHex: string | null;
    isArchived: boolean;
    isApproved: boolean;
    updatedAtEpochMs: number;
    /** Omitted = the phone keeps its value. */
    statementDay?: number | null;
  }
): Promise<SyncMutation> {
  return send(session, "PUT", `/api/v1/accounts/${id}`, body);
}

export function postAccount(
  session: Session,
  id: string,
  body: AccountCreateRequest
): Promise<SyncMutation> {
  return request(session, `/api/v1/accounts/${id}`, {
    method: "POST",
    body: JSON.stringify(body),
  });
}

export function deleteAccount(
  session: Session,
  id: string,
  updatedAtEpochMs: number
): Promise<SyncMutation> {
  return send(session, "DELETE", `/api/v1/accounts/${id}`, { updatedAtEpochMs });
}

export function putStatementPayment(
  session: Session,
  id: string,
  body: {
    paidMinor: number;
    status: string;
    updatedAtEpochMs: number;
  }
): Promise<SyncMutation> {
  return send(session, "PUT", `/api/v1/statements/${id}/payment`, body);
}

export function importStatement(
  session: Session,
  body: StatementImportRequest
): Promise<StatementImportResponse> {
  return request(session, "/api/v1/imports/statements", {
    method: "POST",
    body: JSON.stringify(body),
  });
}

export function fetchBudgets(session: Session): Promise<SyncBudgetsResponse> {
  return request(session, "/api/v1/budgets");
}

export function putBudgets(
  session: Session,
  body: SyncBudgetsReplaceBody
): Promise<SyncBudgetsResponse> {
  return request(session, "/api/v1/budgets", {
    method: "PUT",
    body: JSON.stringify(body),
  });
}

export function fetchRules(session: Session): Promise<SyncRulesResponse> {
  return request(session, "/api/v1/rules");
}

export function putRules(
  session: Session,
  body: SyncRulesReplaceBody
): Promise<SyncRulesResponse> {
  return request(session, "/api/v1/rules", {
    method: "PUT",
    body: JSON.stringify(body),
  });
}

export async function fetchCategories(session: Session): Promise<SyncLedgerCategory[]> {
  try {
    const body: SyncCategoriesResponse = await request(session, "/api/v1/categories");
    return body.items;
  } catch (err) {
    if (err instanceof SyncApiError && err.status === 404) {
      return [];
    }
    throw err;
  }
}

export function putCategories(
  session: Session,
  body: SyncCategoriesReplaceBody
): Promise<SyncCategoriesResponse> {
  return request(session, "/api/v1/categories", {
    method: "PUT",
    body: JSON.stringify(body),
  });
}

/** Includes tombstones. Phones without the rewards route (404) read as no entries. */
export async function fetchRewardEntries(session: Session): Promise<SyncRewardEntry[]> {
  try {
    const body: SyncRewardEntriesResponse = await request(
      session,
      "/api/v1/rewards?afterUpdatedAtEpochMs=0"
    );
    return body.items;
  } catch (err) {
    if (err instanceof SyncApiError && err.status === 404) {
      return [];
    }
    throw err;
  }
}

/** Saved statement summaries. Phones without the route (404) read as none. */
export async function fetchStatementSummaries(session: Session): Promise<SyncStatementSummary[]> {
  try {
    const body: SyncStatementSummariesResponse = await request(session, "/api/v1/rewards/statements");
    return body.items;
  } catch (err) {
    if (err instanceof SyncApiError && err.status === 404) {
      return [];
    }
    throw err;
  }
}

export function postRewardEntry(
  session: Session,
  body: RewardEntryCreateRequest
): Promise<SyncRewardEntry> {
  return request(session, "/api/v1/rewards", {
    method: "POST",
    body: JSON.stringify(body),
  });
}

export async function deleteRewardEntry(session: Session, id: string): Promise<void> {
  await request(session, `/api/v1/rewards/${encodeURIComponent(id)}`, { method: "DELETE" });
}

/** null clears the value per point. */
export async function putPointValue(
  session: Session,
  accountId: string,
  pointValueMilliRupees: number | null
): Promise<void> {
  await request(session, `/api/v1/rewards/value/${encodeURIComponent(accountId)}`, {
    method: "PUT",
    body: JSON.stringify({ pointValueMilliRupees }),
  });
}
