import {
  createTransaction,
  deleteAccount,
  deleteRewardEntry,
  fetchRewardEntries,
  fetchStatementSummaries,
  postRewardEntry,
  putPointValue,
  deleteTransaction,
  getHealth,
  postAccount,
  pullAllAccounts,
  pullAllStatements,
  pullAllTransactions,
  fetchCategories,
  putAccount,
  putAnnotations,
  putCategory,
  putStatementPayment,
  SyncApiError,
  pullAllCounterparties,
  type Session,
} from "../api/syncClient";
import type {
  CreateTransactionRequest,
  RewardKind,
  SyncAccount,
  SyncConflict,
  SyncLedgerCategory,
  SyncRewardEntry,
  SyncStatementSummary,
  SyncStatement,
  SyncTransaction,
  SyncCounterparty,
} from "../api/types";
import { accountNeedsApproval } from "../accounts/accountSetup";
import { loadRules, matchRule } from "../rules/merchantRules";
import { navigate } from "../router";
import { normalizeTags } from "../transactions/tags";

const DELETE_DELAY_MS = 5000;
/** The phone locks PIN attempts for 30 seconds after five wrong tries. */
const PIN_LOCK_MS = 30_000;

export type ToastState = {
  message: string;
  actionLabel?: string;
  onAction?: () => void;
} | null;

/** Why the web session is not connected. `null` means connected or never tried. */
export type ConnectFailure = "wrong-pin" | "locked" | "unreachable" | "session-ended" | "other";

class LedgerStore {
  session = $state<Session | null>(null);
  rows = $state<Map<string, SyncTransaction>>(new Map());
  accounts = $state<Map<string, SyncAccount>>(new Map());
  statements = $state<Map<string, SyncStatement>>(new Map());
  /** Includes tombstones (deletedAtEpochMs set); read live ones through activeRewardEntries. */
  rewardEntries = $state<SyncRewardEntry[]>([]);
  /** Rewards and charges saved from imported card statements. */
  statementSummaries = $state<SyncStatementSummary[]>([]);
  categories = $state<SyncLedgerCategory[]>([]);
  counterparties = $state<SyncCounterparty[]>([]);
  isLoading = $state(false);
  lastSyncedAtEpochMs = $state<number | null>(null);
  error = $state<string | null>(null);
  failure = $state<ConnectFailure | null>(null);
  lockedUntilEpochMs = $state<number | null>(null);
  toast = $state<ToastState>(null);
  pendingDeletes = $state<Map<string, ReturnType<typeof setTimeout>>>(new Map());

  get activeRows(): SyncTransaction[] {
    return [...this.rows.values()]
      .filter((row) => row.deletedAtEpochMs === null)
      .sort((a, b) => b.occurredAtEpochMs - a.occurredAtEpochMs);
  }

  get activeAccounts(): SyncAccount[] {
    return [...this.accounts.values()].filter((row) => row.deletedAtEpochMs === null);
  }

  get activeStatements(): SyncStatement[] {
    return [...this.statements.values()].filter((row) => row.deletedAtEpochMs === null);
  }

  get activeRewardEntries(): SyncRewardEntry[] {
    return this.rewardEntries.filter((e) => e.deletedAtEpochMs === null);
  }

  get pendingReview(): SyncTransaction[] {
    return this.activeRows.filter((row) => {
      if (row.categoryId !== null) {
        return false;
      }
      if (row.accountId === null) {
        return true;
      }
      const account = this.accounts.get(row.accountId);
      return (
        account !== undefined &&
        account.deletedAtEpochMs === null &&
        account.isApproved
      );
    });
  }

  get needsApprovalAccounts(): SyncAccount[] {
    return this.activeAccounts
      .filter((row) => accountNeedsApproval(row))
      .sort((a, b) => a.displayName.localeCompare(b.displayName));
  }

  get approvedAccounts(): SyncAccount[] {
    return this.activeAccounts.filter((row) => row.isApproved && !row.isArchived);
  }

  rowsForAccount(accountId: string): SyncTransaction[] {
    return this.activeRows.filter((row) => row.accountId === accountId);
  }

  accountName(accountId: string | null): string | null {
    if (accountId === null) {
      return null;
    }
    return this.accounts.get(accountId)?.displayName ?? null;
  }

  clearSession(): void {
    for (const timer of this.pendingDeletes.values()) {
      clearTimeout(timer);
    }
    this.pendingDeletes = new Map();
    this.session = null;
    this.rows = new Map();
    this.accounts = new Map();
    this.statements = new Map();
    this.rewardEntries = [];
    this.statementSummaries = [];
    this.categories = [];
    this.counterparties = [];
    this.error = null;
    this.toast = null;
    this.lastSyncedAtEpochMs = null;
  }

  async connect(baseUrl: string, pin: string): Promise<void> {
    this.isLoading = true;
    this.error = null;
    this.failure = null;
    try {
      await getHealth(baseUrl);
      const session: Session = { baseUrl, pin };
      await this.loadAll(session);
      this.session = session;
      await this.applyMatchingRules();
      navigate({ name: "overview" });
    } catch (err) {
      this.clearSession();
      this.error = describeError(err);
      this.noteFailure(err, false);
      throw err;
    } finally {
      this.isLoading = false;
    }
  }

  async refresh(): Promise<void> {
    const session = this.session;
    if (session === null) {
      return;
    }
    this.isLoading = true;
    this.error = null;
    try {
      await this.loadAll(session);
      await this.applyMatchingRules();
    } catch (err) {
      this.handleAuthError(err);
      this.error = describeError(err);
    } finally {
      this.isLoading = false;
    }
  }

  /** Sets failure + lock time. A 401/429 during a live session means the phone ended it. */
  private noteFailure(err: unknown, duringSession: boolean): void {
    this.failure = classifyFailure(err, duringSession);
    this.lockedUntilEpochMs = this.failure === "locked" ? Date.now() + PIN_LOCK_MS : null;
  }

  private async loadAll(session: Session): Promise<void> {
    const [items, accounts, statements, categories, rewardEntries, statementSummaries, counterparties] = await Promise.all([
      pullAllTransactions(session),
      pullAllAccounts(session),
      pullAllStatements(session),
      fetchCategories(session),
      fetchRewardEntries(session),
      fetchStatementSummaries(session),
      pullAllCounterparties(session).catch((error: unknown) => {
        return error instanceof SyncApiError && error.status === 404
          ? []
          : Promise.reject(error);
      }),
    ]);
    this.rewardEntries = rewardEntries;
    this.statementSummaries = statementSummaries;
    this.rows = new Map(items.map((item) => [item.id, item]));
    this.accounts = new Map(accounts.map((item) => [item.id, item]));
    this.statements = new Map(statements.map((item) => [item.id, item]));
    this.categories = categories;
    this.counterparties = counterparties;
    this.lastSyncedAtEpochMs = Date.now();
  }

  async setCategory(id: string, categoryId: string | null): Promise<void> {
    const session = this.session;
    const current = this.rows.get(id);
    if (session === null || current === undefined || current.deletedAtEpochMs !== null) {
      return;
    }
    const previousCategory: string | null = current.categoryId;
    this.patchRow(id, { categoryId });
    try {
      const result = await mutateNewer(current, async (updatedAtEpochMs) =>
        putCategory(session, id, categoryId, updatedAtEpochMs)
      );
      this.patchRow(id, {
        categoryId,
        updatedAtEpochMs: result.updatedAtEpochMs,
      });
      this.showToast({
        message: categoryId === null ? "Category cleared" : `Categorized as ${categoryId}`,
        actionLabel: "Undo",
        onAction: () => {
          void this.setCategory(id, previousCategory);
        },
      });
    } catch (err) {
      this.patchRow(id, { categoryId: previousCategory });
      await this.handleSaveError(err, () => this.setCategory(id, categoryId));
    }
  }

  async setAnnotations(
    id: string,
    note: string | null,
    tags: readonly string[]
  ): Promise<void> {
    const session = this.session;
    const current = this.rows.get(id);
    if (session === null || current === undefined || current.deletedAtEpochMs !== null) {
      return;
    }
    const cleanedNote: string | null = note?.trim() ? note.trim() : null;
    const cleanedTags: string[] = normalizeTags(tags);
    const previousNote: string | null = current.note ?? null;
    const previousTags: string[] = current.tags ?? [];
    this.patchRow(id, { note: cleanedNote, tags: cleanedTags });
    try {
      const result = await mutateNewer(current, async (updatedAtEpochMs) =>
        putAnnotations(session, id, cleanedNote, cleanedTags, updatedAtEpochMs)
      );
      this.patchRow(id, {
        note: cleanedNote,
        tags: cleanedTags,
        updatedAtEpochMs: result.updatedAtEpochMs,
      });
      this.showToast({
        message: "Note and tags saved",
        actionLabel: "Undo",
        onAction: () => {
          void this.setAnnotations(id, previousNote, previousTags);
        },
      });
    } catch (err) {
      this.patchRow(id, { note: previousNote, tags: previousTags });
      await this.handleSaveError(err, () => this.setAnnotations(id, cleanedNote, cleanedTags));
    }
  }

  async updateAccount(
    id: string,
    patch: {
      displayName: string;
      creditLimitMinor: number | null;
      rewardBaseBps: number | null;
      rewardCategoryJson: string | null;
      colorHex: string | null;
      isArchived: boolean;
      isApproved: boolean;
    }
  ): Promise<void> {
    const session = this.session;
    const current = this.accounts.get(id);
    if (session === null || current === undefined || current.deletedAtEpochMs !== null) {
      return;
    }
    const snapshot: SyncAccount = { ...current };
    this.patchAccount(id, { ...patch });
    try {
      let updatedAtEpochMs: number = Math.max(Date.now(), current.updatedAtEpochMs + 1);
      try {
        const result = await putAccount(session, id, { ...patch, updatedAtEpochMs });
        this.patchAccount(id, { ...patch, updatedAtEpochMs: result.updatedAtEpochMs });
      } catch (err) {
        if (!(err instanceof SyncApiError) || err.status !== 409) {
          throw err;
        }
        const conflict = err.body as SyncConflict | undefined;
        updatedAtEpochMs = Math.max(
          Date.now(),
          (conflict?.currentUpdatedAtEpochMs ?? current.updatedAtEpochMs) + 1
        );
        const result = await putAccount(session, id, { ...patch, updatedAtEpochMs });
        this.patchAccount(id, { ...patch, updatedAtEpochMs: result.updatedAtEpochMs });
      }
      this.showToast({ message: "Card updated" });
    } catch (err) {
      this.accounts = new Map(this.accounts).set(id, snapshot);
      this.handleAuthError(err);
      this.error = describeError(err);
    }
  }

  async createAccount(input: {
    displayName: string;
    kind: string;
    bankCode: string;
    lastDigits: string;
    creditLimitMinor: number | null;
    rewardBaseBps: number | null;
  }): Promise<string | null> {
    const session = this.session;
    if (session === null) {
      return null;
    }
    const id: string = crypto.randomUUID();
    const updatedAtEpochMs: number = Date.now();
    const created: SyncAccount = {
      id,
      displayName: input.displayName,
      kind: input.kind,
      bankCode: input.bankCode,
      lastDigits: input.lastDigits,
      currencyCode: "INR",
      creditLimitMinor: input.creditLimitMinor,
      rewardBaseBps: input.rewardBaseBps,
      rewardCategoryJson: null,
      colorHex: null,
      isArchived: false,
      isApproved: true,
      updatedAtEpochMs,
      deletedAtEpochMs: null,
    };
    this.accounts = new Map(this.accounts).set(id, created);
    try {
      const result = await postAccount(session, id, {
        displayName: input.displayName,
        kind: input.kind,
        bankCode: input.bankCode,
        lastDigits: input.lastDigits,
        currencyCode: "INR",
        creditLimitMinor: input.creditLimitMinor,
        rewardBaseBps: input.rewardBaseBps,
        rewardCategoryJson: null,
        colorHex: null,
        isArchived: false,
        isApproved: true,
        updatedAtEpochMs,
      });
      this.patchAccount(id, { updatedAtEpochMs: result.updatedAtEpochMs });
      this.showToast({ message: "Card added" });
      return id;
    } catch (err) {
      const next = new Map(this.accounts);
      next.delete(id);
      this.accounts = next;
      this.handleAuthError(err);
      this.error = describeError(err);
      if (err instanceof SyncApiError && err.status === 409) {
        await this.refresh();
      }
      return null;
    }
  }

  async approveAccount(
    id: string,
    patch: {
      displayName: string;
      creditLimitMinor: number | null;
      rewardBaseBps: number | null;
    }
  ): Promise<void> {
    const current = this.accounts.get(id);
    if (current === undefined) {
      return;
    }
    await this.updateAccount(id, {
      displayName: patch.displayName,
      creditLimitMinor: patch.creditLimitMinor,
      rewardBaseBps: patch.rewardBaseBps,
      rewardCategoryJson: current.rewardCategoryJson,
      colorHex: current.colorHex,
      isArchived: false,
      isApproved: true,
    });
  }

  async rejectAccount(id: string): Promise<void> {
    const session = this.session;
    const current = this.accounts.get(id);
    if (session === null || current === undefined || current.deletedAtEpochMs !== null) {
      return;
    }
    const snapshot: SyncAccount = { ...current };
    this.patchAccount(id, { deletedAtEpochMs: Date.now() });
    try {
      let updatedAtEpochMs: number = Math.max(Date.now(), current.updatedAtEpochMs + 1);
      try {
        const result = await deleteAccount(session, id, updatedAtEpochMs);
        this.patchAccount(id, {
          deletedAtEpochMs: result.updatedAtEpochMs,
          updatedAtEpochMs: result.updatedAtEpochMs,
        });
      } catch (err) {
        if (!(err instanceof SyncApiError) || err.status !== 409) {
          throw err;
        }
        const conflict = err.body as SyncConflict | undefined;
        updatedAtEpochMs = Math.max(
          Date.now(),
          (conflict?.currentUpdatedAtEpochMs ?? current.updatedAtEpochMs) + 1
        );
        const result = await deleteAccount(session, id, updatedAtEpochMs);
        this.patchAccount(id, {
          deletedAtEpochMs: result.updatedAtEpochMs,
          updatedAtEpochMs: result.updatedAtEpochMs,
        });
      }
      this.showToast({ message: "Card rejected" });
    } catch (err) {
      this.accounts = new Map(this.accounts).set(id, snapshot);
      this.handleAuthError(err);
      this.error = describeError(err);
    }
  }

  async markStatementPaid(id: string): Promise<void> {
    const current = this.statements.get(id);
    if (current === undefined || current.deletedAtEpochMs !== null || current.status === "PAID") {
      return;
    }
    await this.updateStatementPayment(id, {
      paidMinor: current.totalDueMinor,
      status: "PAID",
    });
  }

  async reopenStatement(id: string): Promise<void> {
    const current = this.statements.get(id);
    if (current === undefined || current.deletedAtEpochMs !== null || current.status !== "PAID") {
      return;
    }
    const status: string = current.dueDateEpochMs < Date.now() ? "OVERDUE" : "OPEN";
    await this.updateStatementPayment(id, {
      paidMinor: 0,
      status,
    });
  }

  private async updateStatementPayment(
    id: string,
    patch: { paidMinor: number; status: string }
  ): Promise<void> {
    const session = this.session;
    const current = this.statements.get(id);
    if (session === null || current === undefined) {
      return;
    }
    const snapshot: SyncStatement = { ...current };
    this.patchStatement(id, patch);
    try {
      let updatedAtEpochMs: number = Math.max(Date.now(), current.updatedAtEpochMs + 1);
      try {
        const result = await putStatementPayment(session, id, { ...patch, updatedAtEpochMs });
        this.patchStatement(id, { ...patch, updatedAtEpochMs: result.updatedAtEpochMs });
      } catch (err) {
        if (!(err instanceof SyncApiError) || err.status !== 409) {
          throw err;
        }
        const conflict = err.body as SyncConflict | undefined;
        updatedAtEpochMs = Math.max(
          Date.now(),
          (conflict?.currentUpdatedAtEpochMs ?? current.updatedAtEpochMs) + 1
        );
        const result = await putStatementPayment(session, id, { ...patch, updatedAtEpochMs });
        this.patchStatement(id, { ...patch, updatedAtEpochMs: result.updatedAtEpochMs });
      }
      this.showToast({
        message: patch.status === "PAID" ? "Marked as paid" : "Payment cleared",
        actionLabel: patch.status === "PAID" ? "Undo" : undefined,
        onAction:
          patch.status === "PAID"
            ? () => {
                void this.reopenStatement(id);
              }
            : undefined,
      });
    } catch (err) {
      this.statements = new Map(this.statements).set(id, snapshot);
      this.handleAuthError(err);
      this.error = describeError(err);
    }
  }

  /** Points are phone records, not a bank balance. Returns true once the phone saved the entry. */
  async addRewardEntry(input: {
    accountId: string;
    kind: RewardKind;
    points: number;
    occurredAtEpochMs: number;
    note: string | null;
  }): Promise<boolean> {
    return this.rewardMutation("Points saved", "add these points", async (session) => {
      await postRewardEntry(session, input);
      this.rewardEntries = await fetchRewardEntries(session);
    });
  }

  async deleteRewardEntry(id: string): Promise<boolean> {
    return this.rewardMutation("Points entry deleted", "delete this entry", async (session) => {
      await deleteRewardEntry(session, id);
      this.rewardEntries = await fetchRewardEntries(session);
    });
  }

  /** null clears the value per point. */
  async setPointValue(accountId: string, pointValueMilliRupees: number | null): Promise<boolean> {
    const message: string = pointValueMilliRupees === null ? "Point value cleared" : "Point value saved";
    return this.rewardMutation(message, "save the point value", async (session) => {
      await putPointValue(session, accountId, pointValueMilliRupees);
      const accounts = await pullAllAccounts(session);
      this.accounts = new Map(accounts.map((item) => [item.id, item]));
    });
  }

  private async rewardMutation(
    success: string,
    action: string,
    run: (session: Session) => Promise<void>
  ): Promise<boolean> {
    const session = this.session;
    if (session === null) {
      return false;
    }
    this.error = null;
    try {
      await run(session);
      this.showToast({ message: success });
      return true;
    } catch (err) {
      this.handleAuthError(err);
      this.error = describeRewardError(err, action);
      return false;
    }
  }

  /** Inserts a reviewed row on the phone (same as Home "Add a spend"). Throws on failure; nothing is kept locally. */
  async addSpend(input: CreateTransactionRequest): Promise<void> {
    const session = this.session;
    if (session === null) {
      throw new Error("Not connected to the phone.");
    }
    try {
      await createTransaction(session, input);
      await this.loadAll(session);
    } catch (err) {
      this.handleAuthError(err);
      throw err;
    }
  }

  scheduleDelete(id: string): void {
    const session = this.session;
    const current = this.rows.get(id);
    if (session === null || current === undefined || current.deletedAtEpochMs !== null) {
      return;
    }
    const existing = this.pendingDeletes.get(id);
    if (existing !== undefined) {
      clearTimeout(existing);
    }
    const snapshot: SyncTransaction = { ...current };
    this.patchRow(id, { deletedAtEpochMs: Date.now() });
    const timer = setTimeout(() => {
      void this.commitDelete(id, snapshot);
    }, DELETE_DELAY_MS);
    const next = new Map(this.pendingDeletes);
    next.set(id, timer);
    this.pendingDeletes = next;
    this.showToast({
      message: "Transaction will be deleted",
      actionLabel: "Undo",
      onAction: () => this.cancelDelete(id, snapshot),
    });
  }

  private cancelDelete(id: string, snapshot: SyncTransaction): void {
    const timer = this.pendingDeletes.get(id);
    if (timer !== undefined) {
      clearTimeout(timer);
    }
    const next = new Map(this.pendingDeletes);
    next.delete(id);
    this.pendingDeletes = next;
    this.rows = new Map(this.rows).set(id, snapshot);
    this.showToast({ message: "Delete cancelled" });
  }

  private async commitDelete(id: string, snapshot: SyncTransaction): Promise<void> {
    const session = this.session;
    const nextPending = new Map(this.pendingDeletes);
    nextPending.delete(id);
    this.pendingDeletes = nextPending;
    if (session === null) {
      return;
    }
    try {
      const result = await mutateNewer(snapshot, async (updatedAtEpochMs) =>
        deleteTransaction(session, id, updatedAtEpochMs)
      );
      this.patchRow(id, {
        deletedAtEpochMs: result.updatedAtEpochMs,
        updatedAtEpochMs: result.updatedAtEpochMs,
      });
    } catch (err) {
      this.rows = new Map(this.rows).set(id, snapshot);
      await this.handleSaveError(err, () => this.commitDelete(id, this.rows.get(id) ?? snapshot));
    }
  }

  async applyMatchingRules(options: { announce?: boolean } = {}): Promise<number> {
    const session = this.session;
    if (session === null) {
      return 0;
    }
    const rules = loadRules();
    if (rules.length === 0) {
      if (options.announce) {
        this.showToast({ message: "No merchant rules saved yet" });
      }
      return 0;
    }
    let applied: number = 0;
    for (const row of [...this.pendingReview]) {
      const match = matchRule(row.merchantName, rules);
      if (match === null) {
        continue;
      }
      const before: string | null | undefined = this.rows.get(row.id)?.categoryId;
      await this.setCategoryQuiet(row.id, match.categoryId);
      if (before === null && this.rows.get(row.id)?.categoryId === match.categoryId) {
        applied += 1;
      }
    }
    if (options.announce) {
      this.showToast({
        message:
          applied === 0
            ? "No pending rows matched your rules"
            : `Applied rules to ${applied} transaction${applied === 1 ? "" : "s"}`,
      });
    }
    return applied;
  }

  private async setCategoryQuiet(id: string, categoryId: string): Promise<void> {
    const session = this.session;
    const current = this.rows.get(id);
    if (session === null || current === undefined || current.categoryId !== null) {
      return;
    }
    try {
      const result = await mutateNewer(current, async (updatedAtEpochMs) =>
        putCategory(session, id, categoryId, updatedAtEpochMs)
      );
      this.patchRow(id, {
        categoryId,
        updatedAtEpochMs: result.updatedAtEpochMs,
      });
    } catch (err) {
      this.handleAuthError(err);
    }
  }

  private async handleSaveError(err: unknown, saveMine: () => Promise<void>): Promise<void> {
    if (err instanceof SyncApiError && err.status === 409) {
      await this.refresh();
      this.showToast({
        message: "Changed on your phone. Showing the phone's version.",
        actionLabel: "Save mine",
        onAction: () => {
          this.dismissToast();
          void saveMine();
        },
      });
      return;
    }
    this.handleAuthError(err);
    this.error = describeError(err);
  }

  private patchRow(id: string, patch: Partial<SyncTransaction>): void {
    const current = this.rows.get(id);
    if (current === undefined) {
      return;
    }
    this.rows = new Map(this.rows).set(id, { ...current, ...patch });
  }

  private patchAccount(id: string, patch: Partial<SyncAccount>): void {
    const current = this.accounts.get(id);
    if (current === undefined) {
      return;
    }
    this.accounts = new Map(this.accounts).set(id, { ...current, ...patch });
  }

  private patchStatement(id: string, patch: Partial<SyncStatement>): void {
    const current = this.statements.get(id);
    if (current === undefined) {
      return;
    }
    this.statements = new Map(this.statements).set(id, { ...current, ...patch });
  }

  showToast(toast: ToastState): void {
    this.toast = toast;
  }

  dismissToast(): void {
    this.toast = null;
  }

  private handleAuthError(err: unknown): void {
    if (err instanceof SyncApiError && (err.status === 401 || err.status === 429)) {
      const duringSession: boolean = this.session !== null;
      this.clearSession();
      this.noteFailure(err, duringSession);
    }
  }
}

/** Pure: how a failed connect or live request should be shown. Network errors are plain TypeErrors. */
export function classifyFailure(err: unknown, duringSession: boolean): ConnectFailure {
  if (err instanceof SyncApiError) {
    if (err.status === 429) {
      return "locked";
    }
    if (err.status === 401) {
      return duringSession ? "session-ended" : "wrong-pin";
    }
    return "other";
  }
  return err instanceof TypeError ? "unreachable" : "other";
}

/** Never retried on 409: a newer phone edit must win unless the user chooses otherwise. */
function mutateNewer(
  current: SyncTransaction,
  mutate: (updatedAtEpochMs: number) => Promise<{ id: string; updatedAtEpochMs: number }>
): Promise<{ id: string; updatedAtEpochMs: number }> {
  return mutate(Math.max(Date.now(), current.updatedAtEpochMs + 1));
}

export function describeError(err: unknown): string {
  if (err instanceof SyncApiError) {
    if (err.status === 401) {
      return "PIN rejected. Copy the current PIN from Sync Mode on the phone.";
    }
    if (err.status === 429) {
      return "PIN locked after repeated failures. Wait 30 seconds and try again.";
    }
    return err.message;
  }
  if (err instanceof Error) {
    return err.message;
  }
  return "Something went wrong";
}

/** Plain words for reward routes; nothing is changed on the phone when these fail. */
function describeRewardError(err: unknown, action: string): string {
  if (err instanceof SyncApiError) {
    if (err.status === 404) {
      return `Could not ${action}: the phone no longer has this card or entry, or its app is too old for rewards. Refresh and try again. Nothing was changed.`;
    }
    if (err.status === 400) {
      return `Could not ${action}: the phone rejected the values. Check the numbers and try again. Nothing was changed.`;
    }
  }
  return describeError(err);
}

export const ledger = new LedgerStore();
