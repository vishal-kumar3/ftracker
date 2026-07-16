<script lang="ts">
  import { labelCategory } from "../categories";
  import {
    BUDGETABLE_CATEGORIES,
    loadBudgets,
    saveBudgets,
    upsertBudget,
    type CategoryBudget,
  } from "../budgets/categoryBudgets";
  import { formatInrMajor } from "../format/money";
  import EmptyState from "./EmptyState.svelte";
  import PageHeader from "./PageHeader.svelte";

  let budgets = $state<CategoryBudget[]>(loadBudgets());
  let categoryId = $state(BUDGETABLE_CATEGORIES[0]);
  let amountMajor = $state("");

  function persist(next: CategoryBudget[]): void {
    budgets = next;
    saveBudgets(next);
  }

  function saveBudget(event: Event): void {
    event.preventDefault();
    const rupees: number = Number(amountMajor);
    if (!Number.isFinite(rupees) || rupees < 1) {
      return;
    }
    const amountMinor: number = Math.round(rupees * 100);
    persist(upsertBudget(budgets, categoryId, amountMinor));
    amountMajor = "";
  }

  function removeBudget(id: string): void {
    persist(budgets.filter((row: CategoryBudget): boolean => row.categoryId !== id));
  }
</script>

<section>
  <PageHeader
    title="Budgets"
    description="Stored in this browser only. Monthly caps for the calendar month."
  />

  <form class="add panel responsive-grid responsive-grid--form" onsubmit={saveBudget}>
    <label class="field">
      Category
      <select bind:value={categoryId}>
        {#each BUDGETABLE_CATEGORIES as category}
          <option value={category}>{labelCategory(category)}</option>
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
      />
    </label>
    <button type="submit" class="btn btn-primary">Save budget</button>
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
            {labelCategory(budget.categoryId)} —
            <span class="tabular">{formatInrMajor(budget.amountMinor)}</span>
          </span>
          <button type="button" class="btn btn-danger" onclick={() => removeBudget(budget.categoryId)}
            >Remove</button
          >
        </li>
      {/each}
    </ul>
  {/if}
</section>

<style>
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
    border-bottom: 1px solid var(--border);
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
