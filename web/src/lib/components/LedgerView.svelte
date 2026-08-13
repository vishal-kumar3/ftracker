<script lang="ts">
  import type { SyncTransaction } from "../api/types";
  import {
    applyDashboardFilters,
    sumPeriodTotals,
    uniqueMerchantNames,
  } from "../analytics/dashboardFilters";
  import { catalogOptions } from "../categories";
  import { dashboardFilters } from "../store/dashboardFilters.svelte";
  import { ledger } from "../store/ledger.svelte";
  import { paginate } from "../ui/paginate";
  import EmptyState from "./EmptyState.svelte";
  import FilterBar from "./FilterBar.svelte";
  import PageHeader from "./PageHeader.svelte";
  import PaginationBar from "./PaginationBar.svelte";
  import PeriodSummary from "./PeriodSummary.svelte";
  import TransactionRow from "./TransactionRow.svelte";

  const PAGE_SIZE = 25;
  let page = $state(1);

  $effect(() => {
    const validIds = new Set(ledger.activeAccounts.map((account) => account.id));
    const nextAccounts = dashboardFilters.filters.accountIds.filter((id) => validIds.has(id));
    const validMerchants = new Set(uniqueMerchantNames(ledger.activeRows));
    const nextMerchants = dashboardFilters.filters.merchantNames.filter((name) =>
      validMerchants.has(name)
    );
    if (
      nextAccounts.length !== dashboardFilters.filters.accountIds.length ||
      nextMerchants.length !== dashboardFilters.filters.merchantNames.length
    ) {
      dashboardFilters.patch({ accountIds: nextAccounts, merchantNames: nextMerchants });
    }
  });

  $effect(() => {
    dashboardFilters.filters;
    page = 1;
  });

  const merchants: string[] = $derived(uniqueMerchantNames(ledger.activeRows));

  const filtered: SyncTransaction[] = $derived(
    applyDashboardFilters(ledger.activeRows, dashboardFilters.filters)
  );

  const totals = $derived(sumPeriodTotals(filtered));
  const paged = $derived(paginate(filtered, page, PAGE_SIZE));
  const hasActiveFilters: boolean = $derived(
    filtered.length !== ledger.activeRows.length ||
      dashboardFilters.filters.searchQuery.trim() !== "" ||
      dashboardFilters.filters.accountIds.length > 0 ||
      dashboardFilters.filters.merchantNames.length > 0 ||
      dashboardFilters.filters.dateFrom !== "" ||
      dashboardFilters.filters.dateTo !== "" ||
      dashboardFilters.filters.categoryFilter !== "all" ||
      dashboardFilters.filters.uncategorizedOnly
  );
</script>

<section>
  <PageHeader
    title="Ledger"
    description="Search and filter reviewed transactions. Filters are shared with Overview for this browser tab."
  />

  <FilterBar
    filters={dashboardFilters.filters}
    accounts={ledger.activeAccounts}
    {merchants}
    resultCount={filtered.length}
    categoryOptions={catalogOptions(ledger.categories)}
    onChange={(next) => dashboardFilters.setFilters(next)}
    onClear={() => dashboardFilters.clear()}
  />

  {#if filtered.length > 0}
    <PeriodSummary {totals} />
  {/if}

  {#if filtered.length === 0}
    {#if hasActiveFilters}
      <EmptyState
        title="No matching transactions"
        body="Nothing matches the current search or filters."
        actionLabel="Clear filters"
        onAction={() => dashboardFilters.clear()}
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
      {#each paged.items as row (row.id)}
        <TransactionRow
          {row}
          accountName={ledger.accountName(row.accountId)}
          showCategoryPicker
          linkAccount
          onCategoryChange={(categoryId) => void ledger.setCategory(row.id, categoryId)}
          onAnnotationsChange={(note, tags) => void ledger.setAnnotations(row.id, note, tags)}
          onDelete={() => ledger.scheduleDelete(row.id)}
        />
      {/each}
      <PaginationBar
        page={paged.page}
        pageCount={paged.pageCount}
        from={paged.from}
        to={paged.to}
        total={paged.total}
        label="Ledger pagination"
        onPageChange={(next) => {
          page = next;
        }}
      />
    </div>
  {/if}
</section>

<style>
  .list {
    padding: calc(var(--space) * 0.5) calc(var(--space) * 2);
  }
</style>
