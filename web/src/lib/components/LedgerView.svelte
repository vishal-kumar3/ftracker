<script lang="ts">
  import type { SyncTransaction } from "../api/types";
  import { matchesLedgerSearch } from "../analytics/ledgerSearch";
  import { ledger } from "../store/ledger.svelte";
  import EmptyState from "./EmptyState.svelte";
  import FilterBar from "./FilterBar.svelte";
  import PageHeader from "./PageHeader.svelte";
  import TransactionRow from "./TransactionRow.svelte";

  let searchQuery = $state("");
  let categoryFilter = $state("all");
  let monthFilter = $state("all");
  let accountFilter = $state("all");
  let uncategorizedOnly = $state(false);

  const hasActiveFilters: boolean = $derived(
    searchQuery.trim() !== "" ||
      categoryFilter !== "all" ||
      monthFilter !== "all" ||
      accountFilter !== "all" ||
      uncategorizedOnly
  );

  const filtered: SyncTransaction[] = $derived.by(() => {
    return ledger.activeRows.filter((row) => {
      if (!matchesLedgerSearch(row, searchQuery)) {
        return false;
      }
      if (uncategorizedOnly && row.categoryId !== null) {
        return false;
      }
      if (!uncategorizedOnly && categoryFilter !== "all" && row.categoryId !== categoryFilter) {
        return false;
      }
      if (accountFilter !== "all" && row.accountId !== accountFilter) {
        return false;
      }
      if (monthFilter !== "all") {
        const [yearText, monthText] = monthFilter.split("-");
        const year = Number(yearText);
        const month = Number(monthText) - 1;
        const start = new Date(year, month, 1).getTime();
        const end = new Date(year, month + 1, 1).getTime();
        if (row.occurredAtEpochMs < start || row.occurredAtEpochMs >= end) {
          return false;
        }
      }
      return true;
    });
  });

  function clearFilters(): void {
    searchQuery = "";
    categoryFilter = "all";
    monthFilter = "all";
    accountFilter = "all";
    uncategorizedOnly = false;
  }
</script>

<section>
  <PageHeader
    title="Ledger"
    description="Search and filter reviewed transactions. Categorize or delete without leaving the list."
  />

  <FilterBar
    {searchQuery}
    {categoryFilter}
    {monthFilter}
    {accountFilter}
    accounts={ledger.activeAccounts}
    {uncategorizedOnly}
    resultCount={filtered.length}
    onSearchQuery={(value) => {
      searchQuery = value;
    }}
    onCategoryFilter={(value) => {
      categoryFilter = value;
    }}
    onMonthFilter={(value) => {
      monthFilter = value;
    }}
    onAccountFilter={(value) => {
      accountFilter = value;
    }}
    onUncategorizedOnly={(value) => {
      uncategorizedOnly = value;
    }}
  />

  {#if filtered.length === 0}
    {#if hasActiveFilters}
      <EmptyState
        title="No matching transactions"
        body="Nothing matches the current search or filters."
        actionLabel="Clear filters"
        onAction={clearFilters}
      />
    {:else}
      <EmptyState
        title="No reviewed transactions yet"
        body="Approve transactions on the phone, then refresh this dashboard."
        actionLabel="Refresh"
        onAction={() => void ledger.refresh()}
      />
    {/if}
  {:else}
    <div class="list-stack panel list">
      {#each filtered as row (row.id)}
        <TransactionRow
          {row}
          accountName={ledger.accountName(row.accountId)}
          showCategoryPicker
          linkAccount
          onCategoryChange={(categoryId) => void ledger.setCategory(row.id, categoryId)}
          onDelete={() => ledger.scheduleDelete(row.id)}
        />
      {/each}
    </div>
  {/if}
</section>

<style>
  .list {
    padding: calc(var(--space) * 0.5) calc(var(--space) * 2);
  }
</style>
