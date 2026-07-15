<script lang="ts">
  import type { SyncTransaction } from "../api/types";
  import { matchesLedgerSearch } from "../analytics/ledgerSearch";
  import { ledger } from "../store/ledger.svelte";
  import EmptyState from "./EmptyState.svelte";
  import FilterBar from "./FilterBar.svelte";
  import TransactionRow from "./TransactionRow.svelte";

  let searchQuery = $state("");
  let categoryFilter = $state("all");
  let monthFilter = $state("all");
  let accountFilter = $state("all");
  let uncategorizedOnly = $state(false);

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
</script>

<section>
  <header>
    <h1>Ledger</h1>
    <p>{filtered.length} active transaction{filtered.length === 1 ? "" : "s"}</p>
  </header>

  <FilterBar
    {searchQuery}
    {categoryFilter}
    {monthFilter}
    {accountFilter}
    accounts={ledger.activeAccounts}
    {uncategorizedOnly}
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
    <EmptyState
      title="No matching transactions"
      body="Try clearing search or filters, or refresh after approving more items on the phone."
      actionLabel="Refresh"
      onAction={() => void ledger.refresh()}
    />
  {:else}
    <div class="list">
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
  header {
    margin-bottom: calc(var(--space) * 2);
  }

  h1 {
    margin: 0 0 var(--space);
    font-size: 1.4rem;
    font-weight: 600;
  }

  p {
    margin: 0;
    color: var(--brand-on-surface-variant);
  }

  .list {
    display: grid;
  }
</style>
