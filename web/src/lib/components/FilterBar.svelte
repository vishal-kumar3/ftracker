<script lang="ts">
  import type { SyncAccount } from "../api/types";
  import { CATEGORIES, labelCategory } from "../categories";

  type Props = {
    searchQuery: string;
    categoryFilter: string;
    monthFilter: string;
    accountFilter: string;
    accounts: SyncAccount[];
    uncategorizedOnly: boolean;
    onSearchQuery: (value: string) => void;
    onCategoryFilter: (value: string) => void;
    onMonthFilter: (value: string) => void;
    onAccountFilter: (value: string) => void;
    onUncategorizedOnly: (value: boolean) => void;
  };

  let {
    searchQuery,
    categoryFilter,
    monthFilter,
    accountFilter,
    accounts,
    uncategorizedOnly,
    onSearchQuery,
    onCategoryFilter,
    onMonthFilter,
    onAccountFilter,
    onUncategorizedOnly,
  }: Props = $props();

  const months: { value: string; label: string }[] = $derived.by(() => {
    const now = new Date();
    const options: { value: string; label: string }[] = [{ value: "all", label: "All months" }];
    for (let i = 0; i < 12; i += 1) {
      const date = new Date(now.getFullYear(), now.getMonth() - i, 1);
      const value = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}`;
      const label = date.toLocaleString("en-IN", { month: "short", year: "numeric" });
      options.push({ value, label });
    }
    return options;
  });
</script>

<div class="filters">
  <label class="search">
    Search
    <input
      type="search"
      value={searchQuery}
      placeholder="Merchant, reference, bank, or digits"
      oninput={(event) => onSearchQuery((event.currentTarget as HTMLInputElement).value)}
    />
  </label>
  <label>
    Month
    <select
      value={monthFilter}
      onchange={(event) => onMonthFilter((event.currentTarget as HTMLSelectElement).value)}
    >
      {#each months as month}
        <option value={month.value}>{month.label}</option>
      {/each}
    </select>
  </label>
  <label>
    Account
    <select
      value={accountFilter}
      onchange={(event) => onAccountFilter((event.currentTarget as HTMLSelectElement).value)}
    >
      <option value="all">All accounts</option>
      {#each accounts as account}
        <option value={account.id}>{account.displayName}</option>
      {/each}
    </select>
  </label>
  <label>
    Category
    <select
      value={categoryFilter}
      disabled={uncategorizedOnly}
      onchange={(event) => onCategoryFilter((event.currentTarget as HTMLSelectElement).value)}
    >
      <option value="all">All categories</option>
      {#each CATEGORIES as category}
        <option value={category}>{labelCategory(category)}</option>
      {/each}
    </select>
  </label>
  <label class="check">
    <input
      type="checkbox"
      checked={uncategorizedOnly}
      onchange={(event) => onUncategorizedOnly((event.currentTarget as HTMLInputElement).checked)}
    />
    Uncategorized only
  </label>
</div>

<style>
  .filters {
    display: flex;
    flex-wrap: wrap;
    gap: calc(var(--space) * 2);
    align-items: end;
    margin-bottom: calc(var(--space) * 2);
  }

  label {
    display: grid;
    gap: calc(var(--space) * 0.5);
    font-size: 0.85rem;
    color: var(--brand-on-surface-variant);
  }

  .search {
    flex: 1 1 14rem;
    min-width: 12rem;
  }

  select,
  input[type="search"] {
    padding: calc(var(--space) * 0.75) var(--space);
    border: 1px solid var(--border);
    border-radius: 4px;
    background: var(--brand-surface);
    color: inherit;
    font: inherit;
  }

  .check {
    display: flex;
    align-items: center;
    gap: var(--space);
    padding-bottom: calc(var(--space) * 0.75);
  }
</style>
