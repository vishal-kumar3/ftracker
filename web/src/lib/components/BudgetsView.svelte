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
  <header>
    <h1>Category budgets</h1>
    <p>
      Stored in this browser only. Monthly caps for the calendar month.
    </p>
  </header>

  <form class="add" onsubmit={saveBudget}>
    <label>
      Category
      <select bind:value={categoryId}>
        {#each BUDGETABLE_CATEGORIES as category}
          <option value={category}>{labelCategory(category)}</option>
        {/each}
      </select>
    </label>
    <label>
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
    <button type="submit">Save budget</button>
  </form>

  {#if budgets.length === 0}
    <p class="empty">No category budgets yet.</p>
  {:else}
    <ul>
      {#each budgets as budget (budget.categoryId)}
        <li>
          <span>
            {labelCategory(budget.categoryId)} —
            <span class="tabular">{formatInrMajor(budget.amountMinor)}</span>
          </span>
          <button type="button" onclick={() => removeBudget(budget.categoryId)}>Remove</button>
        </li>
      {/each}
    </ul>
  {/if}
</section>

<style>
  header {
    margin-bottom: calc(var(--space) * 3);
  }

  h1 {
    margin: 0 0 var(--space);
    font-size: 1.4rem;
    font-weight: 600;
  }

  p {
    margin: 0;
    color: var(--brand-on-surface-variant);
    max-width: 40rem;
  }

  .add {
    display: flex;
    flex-wrap: wrap;
    gap: calc(var(--space) * 2);
    align-items: end;
    margin-bottom: calc(var(--space) * 3);
  }

  label {
    display: grid;
    gap: calc(var(--space) * 0.5);
    font-size: 0.85rem;
    color: var(--brand-on-surface-variant);
  }

  input,
  select {
    padding: calc(var(--space) * 0.75) var(--space);
    border: 1px solid var(--border);
    border-radius: 4px;
    background: var(--brand-surface);
  }

  button {
    padding: calc(var(--space) * 1) calc(var(--space) * 1.5);
    border: 1px solid var(--border);
    border-radius: 4px;
    background: transparent;
  }

  .add button {
    border: none;
    background: var(--brand-primary);
    color: var(--brand-on-primary);
  }

  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }

  li {
    display: flex;
    justify-content: space-between;
    gap: calc(var(--space) * 2);
    padding: calc(var(--space) * 1.5) 0;
    border-bottom: 1px solid var(--border);
  }

  .empty {
    margin-top: calc(var(--space) * 2);
  }
</style>
