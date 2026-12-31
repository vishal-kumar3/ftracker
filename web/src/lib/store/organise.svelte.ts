import { untrack } from "svelte";
import { fetchBudgets, fetchRules, putBudgets, putRules, type Session } from "../api/syncClient";
import { loadBudgets, saveBudgets, type CategoryBudget } from "../budgets/categoryBudgets";
import { loadRules, saveRules, type MerchantRule } from "../rules/merchantRules";
import { ledger } from "./ledger.svelte";

class OrganiseStore {
  budgets = $state<CategoryBudget[]>(loadBudgets());
  rules = $state<MerchantRule[]>(loadRules());
  syncError = $state<string | null>(null);
  #edits: number = 0;

  /**
   * Pulls budgets and rules from the phone (Room wins). An empty phone with a non-empty browser cache
   * migrates it once. Skips the result if a local save happened while the pull was in flight.
   */
  async sync(session: Session): Promise<void> {
    const edits: number = this.#edits;
    try {
      const [remoteBudgets, remoteRules] = await Promise.all([fetchBudgets(session), fetchRules(session)]);
      let budgets: CategoryBudget[] = remoteBudgets.items.map((row) => ({
        categoryId: row.categoryId,
        amountMinor: row.amountMinor,
      }));
      if (budgets.length === 0) {
        const local: CategoryBudget[] = loadBudgets();
        if (local.length > 0) {
          await putBudgets(session, { budgets: local });
          budgets = local;
        }
      }
      let rules: MerchantRule[] = remoteRules.items.map((row) => ({
        id: row.id,
        merchantContains: row.merchantContains,
        categoryId: row.categoryId,
      }));
      if (rules.length === 0) {
        const local: MerchantRule[] = loadRules();
        if (local.length > 0) {
          await putRules(session, { rules: local });
          rules = local;
        }
      }
      if (edits !== this.#edits) {
        return;
      }
      const rulesChanged: boolean = JSON.stringify(rules) !== JSON.stringify(this.rules);
      this.budgets = budgets;
      saveBudgets(budgets);
      this.rules = rules;
      saveRules(rules);
      this.syncError = null;
      if (rulesChanged) {
        void ledger.applyMatchingRules();
      }
    } catch (error) {
      this.syncError = error instanceof Error ? error.message : "Could not load budgets and rules from the phone.";
    }
  }

  /** "Remember this merchant": saved on the phone, replacing any rule for the same text. */
  async remember(session: Session, merchantContains: string, categoryId: string): Promise<void> {
    const needle: string = merchantContains.trim();
    if (needle === "") return;
    const rule: MerchantRule = {
      id: `rule-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
      merchantContains: needle,
      categoryId,
    };
    const others: MerchantRule[] = this.rules.filter(
      (row) => row.merchantContains.toLowerCase() !== needle.toLowerCase(),
    );
    await this.setRules(session, [...others, rule]);
  }

  /** Optimistic: the cache and screens update at once; a failed save puts the previous list back and throws. */
  async setBudgets(session: Session, next: CategoryBudget[]): Promise<void> {
    const previous: CategoryBudget[] = this.budgets;
    this.#edits += 1;
    this.budgets = next;
    saveBudgets(next);
    try {
      await putBudgets(session, { budgets: next });
    } catch (error) {
      this.budgets = previous;
      saveBudgets(previous);
      throw error;
    }
  }

  async setRules(session: Session, next: MerchantRule[]): Promise<void> {
    const previous: MerchantRule[] = this.rules;
    this.#edits += 1;
    this.rules = next;
    saveRules(next);
    try {
      await putRules(session, { rules: next });
    } catch (error) {
      this.rules = previous;
      saveRules(previous);
      throw error;
    }
    void ledger.applyMatchingRules();
  }
}

export const organise = new OrganiseStore();

// App-level: budgets and rules follow every connect and refresh, so Home and matching see the phone's values.
$effect.root(() => {
  $effect(() => {
    const session: Session | null = ledger.session;
    void ledger.lastSyncedAtEpochMs;
    if (session !== null) {
      untrack(() => {
        void organise.sync(session);
      });
    }
  });
});
