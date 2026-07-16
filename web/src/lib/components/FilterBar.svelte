<script lang="ts">
  import type { SyncAccount } from "../api/types";
  import { CATEGORIES, labelCategory } from "../categories";
  import { onMount } from "svelte";

  type Props = {
    searchQuery: string;
    categoryFilter: string;
    monthFilter: string;
    accountFilter: string;
    accounts: SyncAccount[];
    uncategorizedOnly: boolean;
    resultCount: number;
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
    resultCount,
    onSearchQuery,
    onCategoryFilter,
    onMonthFilter,
    onAccountFilter,
    onUncategorizedOnly,
  }: Props = $props();

  let searchInput: HTMLInputElement | undefined = $state();

  onMount(() => {
    const onKeyDown = (event: KeyboardEvent): void => {
      if (event.key !== "/" || event.metaKey || event.ctrlKey || event.altKey) {
        return;
      }
      const target = event.target;
      if (
        target instanceof HTMLElement &&
        (target.tagName === "INPUT" ||
          target.tagName === "TEXTAREA" ||
          target.tagName === "SELECT" ||
          target.isContentEditable)
      ) {
        return;
      }
      event.preventDefault();
      searchInput?.focus();
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  });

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

  const hasActiveFilters: boolean = $derived(
    searchQuery.trim() !== "" ||
      categoryFilter !== "all" ||
      monthFilter !== "all" ||
      accountFilter !== "all" ||
      uncategorizedOnly
  );

  const accountLabel: string = $derived(
    accounts.find((account) => account.id === accountFilter)?.displayName ?? "Account"
  );

  const monthLabel: string = $derived(
    months.find((month) => month.value === monthFilter)?.label ?? "Month"
  );

  function clearAll(): void {
    onSearchQuery("");
    onCategoryFilter("all");
    onMonthFilter("all");
    onAccountFilter("all");
    onUncategorizedOnly(false);
  }
</script>

<div class="filters" role="search" aria-label="Ledger filters">
  <div class="primary">
    <label class="field search">
      <span class="sr-only">Search transactions</span>
      <input
        class="control"
        type="search"
        bind:this={searchInput}
        value={searchQuery}
        placeholder="Search merchant, reference, bank, or digits"
        oninput={(event) => onSearchQuery((event.currentTarget as HTMLInputElement).value)}
      />
    </label>
    <p class="count" aria-live="polite">
      {resultCount} result{resultCount === 1 ? "" : "s"}
      <span class="shortcut" title="Press / to focus search">/</span>
    </p>
  </div>

  <div class="secondary">
    <label class="field">
      <span>Month</span>
      <select
        class="control"
        value={monthFilter}
        onchange={(event) => onMonthFilter((event.currentTarget as HTMLSelectElement).value)}
      >
        {#each months as month}
          <option value={month.value}>{month.label}</option>
        {/each}
      </select>
    </label>
    <label class="field">
      <span>Account</span>
      <select
        class="control"
        value={accountFilter}
        onchange={(event) => onAccountFilter((event.currentTarget as HTMLSelectElement).value)}
      >
        <option value="all">All accounts</option>
        {#each accounts as account}
          <option value={account.id}>{account.displayName}</option>
        {/each}
      </select>
    </label>
    <label class="field">
      <span>Category</span>
      <select
        class="control"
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

  {#if hasActiveFilters}
    <div class="chips" aria-label="Active filters">
      {#if searchQuery.trim() !== ""}
        <span class="chip">
          Search: {searchQuery.trim()}
          <button type="button" aria-label="Clear search" onclick={() => onSearchQuery("")}>×</button>
        </span>
      {/if}
      {#if monthFilter !== "all"}
        <span class="chip">
          {monthLabel}
          <button type="button" aria-label="Clear month filter" onclick={() => onMonthFilter("all")}
            >×</button
          >
        </span>
      {/if}
      {#if accountFilter !== "all"}
        <span class="chip">
          {accountLabel}
          <button
            type="button"
            aria-label="Clear account filter"
            onclick={() => onAccountFilter("all")}>×</button
          >
        </span>
      {/if}
      {#if uncategorizedOnly}
        <span class="chip">
          Uncategorized
          <button
            type="button"
            aria-label="Clear uncategorized filter"
            onclick={() => onUncategorizedOnly(false)}>×</button
          >
        </span>
      {:else if categoryFilter !== "all"}
        <span class="chip">
          {labelCategory(categoryFilter)}
          <button
            type="button"
            aria-label="Clear category filter"
            onclick={() => onCategoryFilter("all")}>×</button
          >
        </span>
      {/if}
      <button type="button" class="btn btn-ghost clear" onclick={clearAll}>Clear all</button>
    </div>
  {/if}
</div>

<style>
  .filters {
    position: sticky;
    top: calc(var(--space) * 1);
    z-index: 12;
    display: grid;
    gap: calc(var(--space) * 1.5);
    margin-bottom: calc(var(--space) * 2.5);
    padding: calc(var(--space) * 2);
    border: 1px solid var(--border);
    border-radius: var(--radius);
    background: color-mix(in srgb, var(--brand-surface-elevated) 94%, transparent);
    box-shadow: var(--shadow-soft);
    backdrop-filter: blur(8px);
  }

  .primary {
    display: flex;
    flex-wrap: wrap;
    gap: calc(var(--space) * 1.5);
    align-items: center;
  }

  .search {
    flex: 1 1 16rem;
    min-width: 12rem;
  }

  .count {
    display: flex;
    gap: calc(var(--space) * 0.75);
    align-items: center;
    margin: 0;
    color: var(--brand-on-surface-variant);
    font-size: 0.85rem;
    white-space: nowrap;
  }

  .shortcut {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    min-width: 1.35rem;
    height: 1.35rem;
    border: 1px solid var(--border);
    border-radius: 4px;
    color: var(--brand-on-surface-variant);
    font-family: var(--font-mono);
    font-size: 0.75rem;
  }

  .secondary {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(10rem, 1fr));
    gap: calc(var(--space) * 1.5);
    align-items: end;
  }

  .check {
    display: flex;
    align-items: center;
    gap: var(--space);
    min-height: 44px;
    font-size: 0.9rem;
    color: var(--brand-on-surface-variant);
  }

  .chips {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space);
    align-items: center;
    padding-top: calc(var(--space) * 0.5);
    border-top: 1px solid var(--border);
  }

  .clear {
    min-height: 32px;
    font-size: 0.85rem;
  }

  @media (max-width: 900px) {
    .filters {
      top: 3.75rem;
    }
  }

  @media (max-width: 720px) {
    .filters {
      padding: calc(var(--space) * 1.5);
    }

    .secondary {
      grid-template-columns: 1fr 1fr;
    }

    .check {
      grid-column: 1 / -1;
    }
  }

  @media (prefers-reduced-motion: reduce) {
    .filters {
      backdrop-filter: none;
      background: var(--brand-surface-elevated);
    }
  }
</style>
