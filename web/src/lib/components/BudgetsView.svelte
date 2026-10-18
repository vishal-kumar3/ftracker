<script lang="ts">
  import { fetchBudgets, putBudgets, SyncApiError } from "../api/syncClient";
  import { labelCategory } from "../categories";
  import {
    budgetableCatalog,
    loadBudgets,
    saveBudgets,
    upsertBudget,
    type CategoryBudget,
  } from "../budgets/categoryBudgets";
  import { formatInrMajor } from "../format/money";
  import { ledger } from "../store/ledger.svelte";
  import EmptyState from "./EmptyState.svelte";
  import PageHeader from "./PageHeader.svelte";

  let budgets = $state<CategoryBudget[]>(loadBudgets());
  const budgetOptions = $derived(budgetableCatalog(ledger.categories));
  let categoryId = $state(budgetableCatalog([])[0]?.id ?? "dining");
  let amountMajor = $state("");
  let status = $state<string | null>(null);
  let isBusy = $state(false);

  const description = $derived(
    ledger.session !== null
      ? "Phone is source of truth when Sync Mode is connected. Browser cache mirrors the phone."
      : "Connect Sync Mode to store budgets on the phone. Until then, this browser only."
  );

  $effect(() => {
    const session = ledger.session;
    if (session === null) {
      return;
    }
    let cancelled = false;
    void (async (): Promise<void> => {
      isBusy = true;
      status = null;
      try {
        const remote = await fetchBudgets(session);
        if (cancelled) {
          return;
        }
        const phoneBudgets: CategoryBudget[] = remote.items.map((row) => ({
          categoryId: row.categoryId,
          amountMinor: row.amountMinor,
        }));
        if (phoneBudgets.length === 0) {
          const local: CategoryBudget[] = loadBudgets();
          if (local.length > 0) {
            await putBudgets(session, { budgets: local });
            if (cancelled) {
              return;
            }
            budgets = local;
            saveBudgets(local);
            status = "Migrated browser budgets to phone.";
            return;
          }
        }
        budgets = phoneBudgets;
        saveBudgets(phoneBudgets);
      } catch (error) {
        if (!cancelled) {
          status =
            error instanceof SyncApiError
              ? error.message
              : "Could not load budgets from phone.";
        }
      } finally {
        if (!cancelled) {
          isBusy = false;
        }
      }
    })();
    return () => {
      cancelled = true;
    };
  });

  async function persist(next: CategoryBudget[]): Promise<void> {
    budgets = next;
    saveBudgets(next);
    const session = ledger.session;
    if (session === null) {
      return;
    }
    isBusy = true;
    status = null;
    try {
      await putBudgets(session, { budgets: next });
    } catch (error) {
      status =
        error instanceof SyncApiError
          ? error.message
          : "Could not save budgets to phone.";
    } finally {
      isBusy = false;
    }
  }

  function saveBudget(event: Event): void {
    event.preventDefault();
    const rupees: number = Number(amountMajor);
    if (!Number.isFinite(rupees) || rupees < 1) {
      return;
    }
    const amountMinor: number = Math.round(rupees * 100);
    void persist(upsertBudget(budgets, categoryId, amountMinor));
    amountMajor = "";
  }

  function removeBudget(id: string): void {
    void persist(budgets.filter((row: CategoryBudget): boolean => row.categoryId !== id));
  }
</script>

<section>
  <PageHeader title="Budgets" {description} />

  {#if status !== null}
    <p class="status" role="status">{status}</p>
  {/if}

  <form class="add panel responsive-grid responsive-grid--form" onsubmit={saveBudget}>
    <label class="field">
      Category
      <select bind:value={categoryId} disabled={isBusy}>
        {#each budgetOptions as category}
          <option value={category.id}>{category.label}</option>
        {/each}
      </select>
    </label>
    <label class="field">
      Monthly budget (₹)
      <input
        type="number"
        bind:value={amountMajor}
        min="1"
        step="1"
        placeholder="5000"
        required
        disabled={isBusy}
      />
    </label>
    <button type="submit" class="btn btn-primary" disabled={isBusy}>Save budget</button>
  </form>

  {#if budgets.length === 0}
    <EmptyState
      title="No category budgets yet"
      body="Add a monthly cap above. Overview uses these to track burn and exceptions."
    />
  {:else}
    <ul class="panel list">
      {#each budgets as budget (budget.categoryId)}
        <li>
          <span class="copy">
            {labelCategory(budget.categoryId, budgetOptions)} —
            <span class="tabular">{formatInrMajor(budget.amountMinor)}</span>
          </span>
          <button
            type="button"
            class="btn btn-danger"
            disabled={isBusy}
            onclick={() => removeBudget(budget.categoryId)}>Remove</button
          >
        </li>
      {/each}
    </ul>
  {/if}
</section>

<style>
  .status {
    margin: 0 0 calc(var(--space) * 2);
    color: var(--c-text-secondary);
  }

  .add {
    margin-bottom: calc(var(--space) * 3);
  }

  .add .btn-primary {
    justify-self: start;
  }

  .list {
    list-style: none;
    margin: 0;
    padding: calc(var(--space) * 0.5) calc(var(--space) * 2);
  }

  li {
    display: flex;
    flex-wrap: wrap;
    justify-content: space-between;
    gap: calc(var(--space) * 2);
    align-items: center;
    padding: calc(var(--space) * 1.5) 0;
    border-bottom: 1px solid var(--c-border-subtle);
  }

  li:last-child {
    border-bottom: none;
  }

  .copy {
    min-width: 0;
    flex: 1 1 12rem;
    overflow-wrap: anywhere;
  }

  .btn-danger {
    flex-shrink: 0;
  }
</style>
