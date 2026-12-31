import { untrack } from "svelte";
import type { Session } from "../api/syncClient";
import type { Mutation } from "../api/parity/common";
import {
  applyPayeeToSimilar,
  createPayee,
  fetchPayee,
  linkOwnVpa,
  linkPayeeVpa,
} from "../api/parity/payees";
import {
  dismissAlert,
  fetchUnreadableAlerts,
  reparseAlerts,
  restoreAlert,
  teachAlert,
  teachSample,
  type TeachResult,
  type TeachSpan,
  type UnreadableAlert,
} from "../api/parity/alerts";
import {
  approveInboxItem,
  assignInboxAccount,
  clearInbox,
  discardInboxItem,
  fetchInbox,
  markNotDuplicate,
  restoreDuplicateFlag,
  restoreInboxItem,
  unapproveTransaction,
  type InboxItem,
} from "../api/parity/inbox";
import { editTransaction, type TransactionEdit, type TransactionEditResult } from "../api/parity/spends";
import { fetchPhoneSettings, updatePhoneSettings } from "../api/parity/data";
import { ledger } from "../store/ledger.svelte";
import { attempt, endsSession, failureText, messageOf, type Failure, type Outcome } from "./inboxActions";
import { bulkPlan, clampIndex, filterItems, type DateWindow, type InboxFilter } from "./inboxLogic";

export type AccountChoice = { accountId: string; rememberAlias: boolean };

export type PayeeTarget =
  | { kind: "own"; accountId: string; name: string }
  | { kind: "existing"; payeeId: string; name: string }
  | { kind: "new"; name: string; payeeKind: "PERSON" | "MERCHANT" };

/** Dialogs that the Inbox screen shows over itself. Limit and account are asked mid-flow and resolve a promise. */
export type InboxPrompt =
  | { kind: "limit"; accountId: string; accountName: string; rowCount: number; resolve: (minor: number | null) => void }
  | { kind: "account"; item: InboxItem; resolve: (choice: AccountChoice | null) => void }
  | { kind: "payee"; item: InboxItem }
  | { kind: "edit"; item: InboxItem }
  | { kind: "bank"; item: InboxItem }
  | { kind: "teach"; alert: UnreadableAlert }
  | { kind: "similar"; payeeId: string; name: string; count: number }
  | { kind: "discard"; items: InboxItem[] }
  | { kind: "keys" }
  | { kind: "options" }
  | { kind: "filters" }
  | { kind: "clear" };

type Filed = { transactionId: string; updatedAtEpochMs: number };
type FileRow = { item: InboxItem; categoryId: string | null };
type FileResult = { filed: Filed[]; failures: string[]; cancelled: boolean };

class InboxStore {
  items = $state<InboxItem[]>([]);
  alerts = $state<UnreadableAlert[]>([]);
  rankedCategoryIds = $state<string[]>([]);
  loaded = $state(false);
  isLoading = $state(false);
  busy = $state(false);
  error = $state<string | null>(null);
  prompt = $state.raw<InboxPrompt | null>(null);
  filter = $state<InboxFilter>("all");
  dateWindow = $state<DateWindow>("all");
  accountId = $state("");
  view = $state<"card" | "list">("card");
  index = $state(0);
  selected = $state.raw<Set<string>>(new Set());
  autoFile = $state<boolean | null>(null);

  /** Parsed items waiting for review: the rail badge. */
  get count(): number {
    return this.items.length;
  }

  get unreadableCount(): number {
    return this.alerts.length;
  }

  get visible(): InboxItem[] {
    return filterItems(this.items, {
      filter: this.filter,
      accountId: this.accountId,
      window: this.dateWindow,
      now: Date.now(),
    });
  }

  get current(): InboxItem | null {
    const list: InboxItem[] = this.visible;
    return list[clampIndex(this.index, list.length)] ?? null;
  }

  get selectedItems(): InboxItem[] {
    return this.items.filter((item) => this.selected.has(item.transactionId));
  }

  reset(): void {
    this.items = [];
    this.alerts = [];
    this.loaded = false;
    this.error = null;
    this.prompt = null;
    this.selected = new Set();
    this.index = 0;
  }

  async load(): Promise<void> {
    const session: Session | null = ledger.session;
    if (session === null) return;
    this.isLoading = true;
    try {
      const [inbox, alerts] = await Promise.all([fetchInbox(session), fetchUnreadableAlerts(session)]);
      this.items = inbox.items;
      this.rankedCategoryIds = inbox.rankedCategoryIds;
      this.alerts = alerts.items;
      this.error = null;
      this.loaded = true;
      this.selected = new Set([...this.selected].filter((id) => inbox.items.some((item) => item.transactionId === id)));
      this.index = clampIndex(this.index, this.visible.length);
    } catch (err: unknown) {
      if (endsSession(err)) {
        await ledger.refresh();
      }
      this.error = messageOf(err);
    } finally {
      this.isLoading = false;
    }
  }

  setFilter(filter: InboxFilter): void {
    this.filter = filter;
    this.index = 0;
  }

  move(step: 1 | -1): void {
    this.index = clampIndex(this.index + step, this.visible.length);
  }

  goTo(index: number): void {
    this.index = clampIndex(index, this.visible.length);
  }

  toggleSelected(item: InboxItem): void {
    if (item.isPossibleDuplicate) return;
    const next: Set<string> = new Set(this.selected);
    if (next.has(item.transactionId)) next.delete(item.transactionId);
    else next.add(item.transactionId);
    this.selected = next;
  }

  selectAllVisible(): void {
    this.selected = new Set(this.visible.filter((item) => !item.isPossibleDuplicate).map((item) => item.transactionId));
  }

  clearSelection(): void {
    this.selected = new Set();
  }

  open(prompt: InboxPrompt): void {
    this.prompt = prompt;
  }

  close(): void {
    const current: InboxPrompt | null = this.prompt;
    this.prompt = null;
    if (current?.kind === "limit") current.resolve(null);
    if (current?.kind === "account") current.resolve(null);
  }

  answerLimit(minor: number | null): void {
    const current: InboxPrompt | null = this.prompt;
    if (current?.kind !== "limit") return;
    this.prompt = null;
    current.resolve(minor);
  }

  answerAccount(choice: AccountChoice | null): void {
    const current: InboxPrompt | null = this.prompt;
    if (current?.kind !== "account") return;
    this.prompt = null;
    current.resolve(choice);
  }

  private askLimit(accountId: string, rowCount: number): Promise<number | null> {
    return new Promise((resolve) => {
      this.prompt = {
        kind: "limit",
        accountId,
        accountName: ledger.accountName(accountId) ?? "This card",
        rowCount,
        resolve,
      };
    });
  }

  private askAccount(item: InboxItem): Promise<AccountChoice | null> {
    return new Promise((resolve) => {
      this.prompt = { kind: "account", item, resolve };
    });
  }

  private begin(): boolean {
    if (this.busy || ledger.session === null) return false;
    this.busy = true;
    return true;
  }

  private end(): void {
    this.busy = false;
  }

  /** Approve one card. Asks for the account first when the alert named a card we do not know. */
  async approve(item: InboxItem, categoryId: string | null, label: string): Promise<void> {
    if (!this.begin()) return;
    try {
      const session: Session | null = ledger.session;
      if (session === null) return;
      let row: InboxItem = item;
      if (row.needsAccountChoice) {
        const choice: AccountChoice | null = await this.askAccount(row);
        if (choice === null) return;
        const assigned: Outcome<Mutation> = await attempt(() =>
          assignInboxAccount(session, row.transactionId, {
            accountId: choice.accountId,
            rememberAlias: choice.rememberAlias,
            updatedAtEpochMs: row.updatedAtEpochMs,
          }),
        );
        if (!assigned.ok) {
          this.reportFailure(assigned);
          return;
        }
        row = {
          ...row,
          accountId: choice.accountId,
          accountDisplayName: ledger.accountName(choice.accountId),
          needsAccountChoice: false,
          updatedAtEpochMs: assigned.value.updatedAtEpochMs,
        };
        this.items = this.items.map((candidate) => (candidate.transactionId === row.transactionId ? row : candidate));
      }
      const result: FileResult = await this.fileRows([{ item: row, categoryId }]);
      this.announceFiled(result, `Approved as ${label}`);
    } catch (err: unknown) {
      this.reportError(err);
    } finally {
      this.end();
    }
  }

  /** "Two spends": clears the duplicate flag; the spend stays in the Inbox to approve, as on the phone. */
  async notDuplicate(item: InboxItem): Promise<void> {
    const session: Session | null = ledger.session;
    if (session === null || !this.begin()) return;
    try {
      const cleared = await markNotDuplicate(session, item.transactionId, item.updatedAtEpochMs);
      await this.load();
      this.toastUndo("Kept as a separate spend. Approve it when ready.", () => {
        void restoreDuplicateFlag(session, item.transactionId, cleared.duplicateOfId, cleared.updatedAtEpochMs)
          .then(() => this.load())
          .catch((err: unknown) => this.reportError(err));
      });
    } catch (err: unknown) {
      await this.load();
      this.reportError(err);
    } finally {
      this.end();
    }
  }

  /** Bulk approve: skips own-account moves, possible duplicates and rows without an account. */
  async approveSelected(): Promise<void> {
    await this.approveMany(this.selectedItems);
  }

  async approveMany(items: InboxItem[]): Promise<void> {
    if (!this.begin()) return;
    try {
      const plan = bulkPlan(items);
      if (plan.approvable.length === 0) {
        ledger.showToast({ message: "Nothing to approve. Transfers, possible duplicates and rows without an account are skipped." });
        return;
      }
      const result: FileResult = await this.fileRows(plan.approvable.map((item) => ({ item, categoryId: null })));
      const skips: string[] = [];
      if (plan.skippedTransfers > 0) skips.push(`${plan.skippedTransfers} transfer${plan.skippedTransfers === 1 ? "" : "s"}`);
      if (plan.skippedDuplicates > 0) skips.push(`${plan.skippedDuplicates} possible duplicate${plan.skippedDuplicates === 1 ? "" : "s"}`);
      if (plan.skippedNoAccount > 0) skips.push(`${plan.skippedNoAccount} without an account`);
      const skipNote: string = skips.length > 0 ? ` Skipped ${skips.join(", ")}.` : "";
      this.announceFiled(result, `Approved ${result.filed.length}.${skipNote}`);
      this.clearSelection();
    } catch (err: unknown) {
      this.reportError(err);
    } finally {
      this.end();
    }
  }

  async discard(items: InboxItem[]): Promise<void> {
    if (!this.begin()) return;
    try {
      const session: Session | null = ledger.session;
      if (session === null) return;
      const discarded: Filed[] = [];
      let reload: boolean = false;
      let failure: string | null = null;
      for (const item of items) {
        const result: Outcome<Mutation> = await attempt(() =>
          discardInboxItem(session, item.transactionId, item.updatedAtEpochMs),
        );
        if (result.ok) {
          discarded.push({ transactionId: item.transactionId, updatedAtEpochMs: result.value.updatedAtEpochMs });
          this.removeItem(item.transactionId);
        } else {
          reload = true;
          failure = failureText(result);
          if (result.reason !== "conflict") break;
        }
      }
      if (reload) await this.load();
      if (discarded.length > 0) {
        await ledger.refresh();
        const label: string = discarded.length === 1 ? "Discarded" : `Discarded ${discarded.length}`;
        this.toastUndo(label, () => void this.undoDiscard(discarded));
      }
      if (failure !== null) ledger.showToast({ message: failure });
      this.clearSelection();
    } catch (err: unknown) {
      this.reportError(err);
    } finally {
      this.end();
    }
  }

  private async undoDiscard(discarded: Filed[]): Promise<void> {
    const session: Session | null = ledger.session;
    if (session === null) return;
    try {
      for (const row of discarded) {
        await restoreInboxItem(session, row.transactionId, row.updatedAtEpochMs);
      }
      await this.load();
      await ledger.refresh();
      ledger.showToast({ message: "Back in the Inbox" });
    } catch (err: unknown) {
      this.reportError(err);
    }
  }

  private async undoApprove(filed: Filed[]): Promise<void> {
    const session: Session | null = ledger.session;
    if (session === null) return;
    try {
      for (const row of filed) {
        await unapproveTransaction(session, row.transactionId, row.updatedAtEpochMs);
      }
      await this.load();
      await ledger.refresh();
      ledger.showToast({ message: "Moved back to the Inbox" });
    } catch (err: unknown) {
      this.reportError(err);
    }
  }

  /** Save the edit form and approve it in one request, as the phone's edit does. */
  async saveEdit(item: InboxItem, edit: Omit<TransactionEdit, "updatedAtEpochMs" | "creditLimitMinor">): Promise<boolean> {
    if (!this.begin()) return false;
    try {
      const session: Session | null = ledger.session;
      if (session === null) return false;
      const send = (creditLimitMinor?: number): Promise<TransactionEditResult> =>
        editTransaction(session, item.transactionId, {
          ...edit,
          creditLimitMinor,
          updatedAtEpochMs: item.updatedAtEpochMs,
        });
      let result: Outcome<TransactionEditResult> = await attempt(() => send());
      if (!result.ok && result.reason === "limit") {
        const minor: number | null = await this.askLimit(result.accountId, 1);
        if (minor === null) return false;
        result = await attempt(() => send(minor));
      }
      if (!result.ok) {
        if (result.reason === "conflict") {
          await this.load();
          const latest: InboxItem | undefined = this.items.find((row) => row.transactionId === item.transactionId);
          if (latest === undefined) this.close();
          else this.open({ kind: "edit", item: latest });
        }
        ledger.showToast({ message: failureText(result) });
        return false;
      }
      this.removeItem(item.transactionId);
      await ledger.refresh();
      const filed: Filed = { transactionId: item.transactionId, updatedAtEpochMs: result.value.updatedAtEpochMs };
      this.toastUndo("Saved and approved", () => void this.undoApprove([filed]));
      if (result.value.counterpartyId !== null && result.value.similarCount > 0) {
        this.open({
          kind: "similar",
          payeeId: result.value.counterpartyId,
          name: edit.merchantName ?? item.merchantName ?? "this payee",
          count: result.value.similarCount,
        });
      }
      return true;
    } catch (err: unknown) {
      this.reportError(err);
      return false;
    } finally {
      this.end();
    }
  }

  async applySimilar(payeeId: string): Promise<void> {
    const session: Session | null = ledger.session;
    if (session === null) return;
    this.prompt = null;
    try {
      const result = await applyPayeeToSimilar(session, payeeId);
      await ledger.refresh();
      ledger.showToast({ message: `Applied the name to ${result.applied} similar row${result.applied === 1 ? "" : "s"}` });
    } catch (err: unknown) {
      this.reportError(err);
    }
  }

  /** "Who is this UPI ID?": link it to an existing payee, or a new one, and fill past rows too. */
  async linkUpi(item: InboxItem, target: PayeeTarget, applyToPast: boolean): Promise<void> {
    const session: Session | null = ledger.session;
    const vpa: string | null = item.payeeVpa ?? item.payerVpa;
    if (session === null || vpa === null || !this.begin()) return;
    try {
      if (target.kind === "own") {
        await linkOwnVpa(session, target.accountId, vpa, applyToPast);
        this.prompt = null;
        await ledger.refresh();
        await this.load();
        ledger.showToast({ message: `Linked to ${target.name}. Moves to it count as your own.` });
        return;
      }
      const payeeId: string =
        target.kind === "existing" ? target.payeeId : (await createPayee(session, target.name, target.payeeKind)).id;
      const payee = await fetchPayee(session, payeeId);
      const linked = await linkPayeeVpa(session, payeeId, vpa, applyToPast, payee.updatedAtEpochMs);
      this.prompt = null;
      await ledger.refresh();
      await this.load();
      const past: string = applyToPast && linked.linked > 0 ? ` · ${linked.linked} past row${linked.linked === 1 ? "" : "s"} updated` : "";
      ledger.showToast({ message: `Linked ${payee.displayName}${past}` });
    } catch (err: unknown) {
      this.reportError(err);
    } finally {
      this.end();
    }
  }

  async dismissUnreadable(alert: UnreadableAlert): Promise<void> {
    const session: Session | null = ledger.session;
    if (session === null) return;
    try {
      await dismissAlert(session, alert.alertId);
      this.alerts = this.alerts.filter((row) => row.alertId !== alert.alertId);
      this.toastUndo("Set aside", () => void this.restoreUnreadable(alert.alertId));
    } catch (err: unknown) {
      this.reportError(err);
    }
  }

  private async restoreUnreadable(alertId: string): Promise<void> {
    const session: Session | null = ledger.session;
    if (session === null) return;
    try {
      await restoreAlert(session, alertId);
      await this.load();
    } catch (err: unknown) {
      this.reportError(err);
    }
  }

  async reparse(): Promise<void> {
    const session: Session | null = ledger.session;
    if (session === null) return;
    try {
      const result = await reparseAlerts(session);
      await this.load();
      ledger.showToast({ message: `Checked alerts again. ${result.reparsed} updated.` });
    } catch (err: unknown) {
      this.reportError(err);
    }
  }

  /** Teach the format from the tapped parts. `approve: false` only remembers the format. */
  async teach(alert: UnreadableAlert, spans: TeachSpan[], approve: boolean): Promise<void> {
    if (!this.begin()) return;
    try {
      const session: Session | null = ledger.session;
      if (session === null) return;
      const result: Outcome<TeachResult> = await attempt(() => teachAlert(session, alert.alertId, spans, approve));
      if (!result.ok) {
        ledger.showToast({ message: failureText(result) });
        return;
      }
      this.prompt = null;
      await this.load();
      await ledger.refresh();
      const outcome = result.value;
      if (outcome.status === "credit_limit_required" && outcome.transactionId !== null) {
        const row: InboxItem | undefined = this.items.find((candidate) => candidate.transactionId === outcome.transactionId);
        if (row !== undefined) {
          const filed: FileResult = await this.fileRows([{ item: row, categoryId: null }]);
          this.announceFiled(filed, "Filed as a spend");
        }
        return;
      }
      if (outcome.status === "approved") {
        ledger.showToast({ message: "Saved and filed as a spend" });
      } else {
        ledger.showToast({
          message: approve ? "Saved. It is in the Inbox for review." : "Format saved. Similar alerts will be read.",
        });
      }
    } catch (err: unknown) {
      this.reportError(err);
    } finally {
      this.end();
    }
  }

  async sampleFor(alert: UnreadableAlert, spans: TeachSpan[]): Promise<string | null> {
    const session: Session | null = ledger.session;
    if (session === null) return null;
    const result: Outcome<{ sample: string }> = await attempt(() => teachSample(session, alert.alertId, spans));
    if (!result.ok) {
      ledger.showToast({ message: failureText(result) });
      return null;
    }
    return result.value.sample;
  }

  async clearAll(): Promise<void> {
    if (!this.begin()) return;
    try {
      const session: Session | null = ledger.session;
      if (session === null) return;
      const result = await clearInbox(session);
      this.prompt = null;
      this.items = [];
      this.alerts = [];
      this.clearSelection();
      ledger.showToast({ message: `Cleared ${result.cleared} from the Inbox. This cannot be undone.` });
    } catch (err: unknown) {
      this.reportError(err);
    } finally {
      this.end();
    }
  }

  async loadSettings(): Promise<void> {
    const session: Session | null = ledger.session;
    if (session === null) return;
    try {
      this.autoFile = (await fetchPhoneSettings(session)).autoFileFamiliarSpends;
    } catch (err: unknown) {
      this.reportError(err);
    }
  }

  async setAutoFile(isOn: boolean): Promise<void> {
    const session: Session | null = ledger.session;
    if (session === null) return;
    try {
      this.autoFile = (await updatePhoneSettings(session, { autoFileFamiliarSpends: isOn })).autoFileFamiliarSpends;
    } catch (err: unknown) {
      this.autoFile = !isOn;
      this.reportError(err);
    }
  }

  /** Files rows one by one. A card limit is asked once per card; a refused row stops nothing else. */
  private async fileRows(rows: FileRow[]): Promise<FileResult> {
    const session: Session | null = ledger.session;
    const result: FileResult = { filed: [], failures: [], cancelled: false };
    if (session === null) return result;
    const limits: Map<string, number> = new Map();
    let reload: boolean = false;
    for (const [index, row] of rows.entries()) {
      const { item, categoryId } = row;
      const send = (creditLimitMinor?: number): Promise<Mutation> =>
        approveInboxItem(session, item.transactionId, {
          categoryId,
          creditLimitMinor,
          updatedAtEpochMs: item.updatedAtEpochMs,
        });
      let outcome: Outcome<Mutation> = await attempt(() => send());
      if (!outcome.ok && outcome.reason === "limit") {
        let minor: number | null = limits.get(outcome.accountId) ?? null;
        if (minor === null) {
          minor = await this.askLimit(outcome.accountId, rows.length - index);
          if (minor === null) {
            result.cancelled = true;
            break;
          }
          limits.set(outcome.accountId, minor);
        }
        outcome = await attempt(() => send(minor));
      }
      if (outcome.ok) {
        result.filed.push({ transactionId: item.transactionId, updatedAtEpochMs: outcome.value.updatedAtEpochMs });
        this.removeItem(item.transactionId);
        continue;
      }
      if (outcome.reason === "conflict") reload = true;
      result.failures.push(failureText(outcome));
    }
    if (reload) await this.load();
    if (result.filed.length > 0) await ledger.refresh();
    return result;
  }

  private announceFiled(result: FileResult, message: string): void {
    const failure: string | null = result.failures[0] ?? null;
    if (result.filed.length > 0) {
      const filed: Filed[] = result.filed;
      const undo: string = result.failures.length > 0 ? `${message} ${result.failures.length} not approved: ${failure}` : message;
      this.toastUndo(undo, () => void this.undoApprove(filed));
    } else if (failure !== null) {
      ledger.showToast({ message: result.cancelled ? "Nothing was filed." : failure });
    } else if (result.cancelled) {
      ledger.showToast({ message: "Nothing was filed." });
    }
  }

  private toastUndo(message: string, onUndo: () => void): void {
    ledger.showToast({ message, actionLabel: "Undo", onAction: onUndo });
  }

  private removeItem(transactionId: string): void {
    this.items = this.items.filter((item) => item.transactionId !== transactionId);
    if (this.selected.has(transactionId)) {
      const next: Set<string> = new Set(this.selected);
      next.delete(transactionId);
      this.selected = next;
    }
    this.index = clampIndex(this.index, this.visible.length);
  }

  private reportFailure(failure: Failure): void {
    ledger.showToast({ message: failureText(failure) });
  }

  private reportError(err: unknown): void {
    if (endsSession(err)) {
      void ledger.refresh();
      return;
    }
    ledger.showToast({ message: messageOf(err) });
  }
}

export const inbox: InboxStore = new InboxStore();

// App-level: the rail badge and the screen follow every connect and refresh; disconnect drops the alerts.
$effect.root(() => {
  $effect(() => {
    const session: Session | null = ledger.session;
    void ledger.lastSyncedAtEpochMs;
    untrack(() => {
      if (session === null) inbox.reset();
      else void inbox.load();
    });
  });
});
