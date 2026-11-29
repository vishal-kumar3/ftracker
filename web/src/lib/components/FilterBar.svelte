<script lang="ts">
  import type { SyncAccount } from "../api/types";
  import { istYearMonth } from "../analytics/aggregates";
  import {
    datesToMonthPreset,
    hasActiveDashboardFilters,
    monthPresetToDates,
    type DashboardFilters,
  } from "../analytics/dashboardFilters";
  import { catalogOptions, labelCategory, type CategoryOption } from "../categories";
  import { onMount } from "svelte";

  type Props = {
    filters: DashboardFilters;
    accounts: SyncAccount[];
    merchants: string[];
    resultCount: number;
    categoryOptions?: readonly CategoryOption[];
    onChange: (next: DashboardFilters) => void;
    onClear: () => void;
  };

  let {
    filters,
    accounts,
    merchants,
    resultCount,
    categoryOptions = catalogOptions([]),
    onChange,
    onClear,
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
    const { year, monthIndex } = istYearMonth(new Date());
    const options: { value: string; label: string }[] = [{ value: "all", label: "Custom / all" }];
    for (let i = 0; i < 18; i += 1) {
      const date = new Date(Date.UTC(year, monthIndex - i, 1));
      const value = `${date.getUTCFullYear()}-${String(date.getUTCMonth() + 1).padStart(2, "0")}`;
      const label = date.toLocaleString("en-IN", { month: "short", year: "numeric", timeZone: "UTC" });
      options.push({ value, label });
    }
    return options;
  });

  const monthPreset: string = $derived(datesToMonthPreset(filters.dateFrom, filters.dateTo));
  const active: boolean = $derived(hasActiveDashboardFilters(filters));

  function patch(partial: Partial<DashboardFilters>): void {
    onChange({ ...filters, ...partial });
  }

  function toggleAccount(id: string): void {
    const next: string[] = filters.accountIds.includes(id)
      ? filters.accountIds.filter((value) => value !== id)
      : [...filters.accountIds, id];
    patch({ accountIds: next });
  }

  function toggleMerchant(name: string): void {
    const next: string[] = filters.merchantNames.includes(name)
      ? filters.merchantNames.filter((value) => value !== name)
      : [...filters.merchantNames, name];
    patch({ merchantNames: next });
  }

  function onMonthPreset(value: string): void {
    const dates = monthPresetToDates(value);
    patch({ dateFrom: dates.dateFrom, dateTo: dates.dateTo });
  }
</script>

<div class="filters" role="search" aria-label="Dashboard filters">
  <div class="primary">
    <label class="field search">
      <span class="sr-only">Search transactions</span>
      <input
        class="control"
        type="search"
        bind:this={searchInput}
        value={filters.searchQuery}
        placeholder="Search merchant, reference, bank, digits, or raw text"
        oninput={(event) => patch({ searchQuery: (event.currentTarget as HTMLInputElement).value })}
      />
    </label>
    <p class="count" aria-live="polite">
      {resultCount} result{resultCount === 1 ? "" : "s"}
      <span class="shortcut" title="Press / to focus search">/</span>
    </p>
  </div>

  <div class="secondary responsive-grid responsive-grid--filters">
    <label class="field">
      <span>Month preset</span>
      <select
        class="control"
        value={monthPreset}
        onchange={(event) => onMonthPreset((event.currentTarget as HTMLSelectElement).value)}
      >
        {#each months as month}
          <option value={month.value}>{month.label}</option>
        {/each}
      </select>
    </label>
    <label class="field">
      <span>From</span>
      <input
        class="control"
        type="date"
        value={filters.dateFrom}
        onchange={(event) => patch({ dateFrom: (event.currentTarget as HTMLInputElement).value })}
      />
    </label>
    <label class="field">
      <span>To</span>
      <input
        class="control"
        type="date"
        value={filters.dateTo}
        onchange={(event) => patch({ dateTo: (event.currentTarget as HTMLInputElement).value })}
      />
    </label>
    <label class="field">
      <span>Category</span>
      <select
        class="control"
        value={filters.categoryFilter}
        disabled={filters.uncategorizedOnly}
        onchange={(event) =>
          patch({ categoryFilter: (event.currentTarget as HTMLSelectElement).value })}
      >
        <option value="all">All categories</option>
        {#each categoryOptions as category}
          <option value={category.id}>{category.label}</option>
        {/each}
      </select>
    </label>
    <label class="check">
      <input
        type="checkbox"
        checked={filters.uncategorizedOnly}
        onchange={(event) =>
          patch({ uncategorizedOnly: (event.currentTarget as HTMLInputElement).checked })}
      />
      Uncategorized only
    </label>
  </div>

  <div class="multi responsive-grid responsive-grid--filters">
    <details class="picker">
      <summary>
        Accounts
        {#if filters.accountIds.length > 0}
          <span class="badge">{filters.accountIds.length}</span>
        {:else}
          <span class="hint">All</span>
        {/if}
      </summary>
      <div class="menu" role="group" aria-label="Account filter">
        {#if accounts.length === 0}
          <p class="empty">No accounts yet</p>
        {:else}
          {#each accounts as account (account.id)}
            <label class="option">
              <input
                type="checkbox"
                checked={filters.accountIds.includes(account.id)}
                onchange={() => toggleAccount(account.id)}
              />
              <span>{account.displayName}</span>
            </label>
          {/each}
        {/if}
      </div>
    </details>

    <details class="picker">
      <summary>
        Merchants / names
        {#if filters.merchantNames.length > 0}
          <span class="badge">{filters.merchantNames.length}</span>
        {:else}
          <span class="hint">All</span>
        {/if}
      </summary>
      <div class="menu" role="group" aria-label="Merchant filter">
        {#if merchants.length === 0}
          <p class="empty">No merchant names in the ledger yet</p>
        {:else}
          {#each merchants as name (name)}
            <label class="option">
              <input
                type="checkbox"
                checked={filters.merchantNames.includes(name)}
                onchange={() => toggleMerchant(name)}
              />
              <span>{name}</span>
            </label>
          {/each}
        {/if}
      </div>
    </details>
  </div>

  {#if active}
    <div class="chips" aria-label="Active filters">
      {#if filters.searchQuery.trim() !== ""}
        <span class="chip">
          Search: {filters.searchQuery.trim()}
          <button type="button" aria-label="Clear search" onclick={() => patch({ searchQuery: "" })}
            >×</button
          >
        </span>
      {/if}
      {#if filters.dateFrom || filters.dateTo}
        <span class="chip">
          {filters.dateFrom || "…"} → {filters.dateTo || "…"}
          <button
            type="button"
            aria-label="Clear date range"
            onclick={() => patch({ dateFrom: "", dateTo: "" })}>×</button
          >
        </span>
      {/if}
      {#each filters.accountIds as id (id)}
        <span class="chip">
          {accounts.find((account) => account.id === id)?.displayName ?? "Account"}
          <button type="button" aria-label="Remove account" onclick={() => toggleAccount(id)}
            >×</button
          >
        </span>
      {/each}
      {#each filters.merchantNames as name (name)}
        <span class="chip">
          {name}
          <button type="button" aria-label="Remove merchant" onclick={() => toggleMerchant(name)}
            >×</button
          >
        </span>
      {/each}
      {#if filters.uncategorizedOnly}
        <span class="chip">
          Uncategorized
          <button
            type="button"
            aria-label="Clear uncategorized"
            onclick={() => patch({ uncategorizedOnly: false })}>×</button
          >
        </span>
      {:else if filters.categoryFilter !== "all"}
        <span class="chip">
          {labelCategory(filters.categoryFilter, categoryOptions)}
          <button
            type="button"
            aria-label="Clear category"
            onclick={() => patch({ categoryFilter: "all" })}>×</button
          >
        </span>
      {/if}
      <button type="button" class="btn btn-ghost clear" onclick={onClear}>Clear all</button>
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
    border: 1px solid var(--c-border-subtle);
    border-radius: var(--radius-xs);
    background: color-mix(in srgb, var(--c-surface-raised) 94%, transparent);
    box-shadow: var(--elevation-1);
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
    color: var(--c-text-secondary);
    font-size: 0.85rem;
    white-space: nowrap;
  }

  .shortcut {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    min-width: 1.35rem;
    height: 1.35rem;
    border: 1px solid var(--c-border-subtle);
    border-radius: 4px;
    color: var(--c-text-secondary);
    font-size: 0.75rem;
  }

  .check {
    display: flex;
    align-items: center;
    gap: var(--space);
    min-height: 44px;
    font-size: 0.9rem;
    color: var(--c-text-secondary);
  }

  .picker {
    position: relative;
    border: 1px solid var(--c-border-subtle);
    border-radius: var(--radius-xs);
    background: var(--c-surface-canvas);
  }

  .picker summary {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space);
    min-height: 44px;
    padding: 0 calc(var(--space) * 1.5);
    cursor: pointer;
    list-style: none;
    font-size: 0.9rem;
  }

  .picker summary::-webkit-details-marker {
    display: none;
  }

  .badge {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    min-width: 1.4rem;
    height: 1.4rem;
    padding: 0 0.35rem;
    border-radius: 999px;
    background: var(--c-accent-default);
    color: var(--c-text-on-accent);
    font-size: 0.75rem;
    font-weight: 600;
  }

  .hint {
    color: var(--c-text-secondary);
    font-size: 0.8rem;
  }

  .menu {
    display: grid;
    gap: 2px;
    max-height: 14rem;
    overflow: auto;
    padding: var(--space);
    border-top: 1px solid var(--c-border-subtle);
  }

  .option {
    display: flex;
    align-items: flex-start;
    gap: var(--space);
    padding: calc(var(--space) * 0.75);
    border-radius: 4px;
    font-size: 0.9rem;
  }

  .option:hover {
    background: color-mix(in srgb, var(--c-accent-default) 8%, transparent);
  }

  .empty {
    margin: 0;
    padding: var(--space);
    color: var(--c-text-secondary);
    font-size: 0.85rem;
  }

  .chips {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space);
    align-items: center;
    padding-top: calc(var(--space) * 0.5);
    border-top: 1px solid var(--c-border-subtle);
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

    .secondary,
    .multi {
      grid-template-columns: 1fr;
    }

    .check {
      grid-column: 1 / -1;
    }
  }

  @media (prefers-reduced-motion: reduce) {
    .filters {
      backdrop-filter: none;
      background: var(--c-surface-raised);
    }
  }
</style>
