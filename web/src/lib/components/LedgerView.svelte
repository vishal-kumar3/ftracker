<script lang="ts">
  import type { SyncTransaction } from "../api/types";
  import { matchesLedgerSearch } from "../analytics/ledgerSearch";
  import { ledger } from "../store/ledger.svelte";
  import { paginate } from "../ui/paginate";
  import EmptyState from "./EmptyState.svelte";
  import FilterBar from "./FilterBar.svelte";
  import PageHeader from "./PageHeader.svelte";
  import PaginationBar from "./PaginationBar.svelte";
  import TransactionRow from "./TransactionRow.svelte";

  const FILTERS_KEY = "ftracker.ledger.filters";
  const PAGE_SIZE = 25;

  type StoredFilters = {
    searchQuery: string;
    categoryFilter: string;
    monthFilter: string;
    accountFilter: string;
    uncategorizedOnly: boolean;
  };

  function readStoredFilters(): StoredFilters {
    const fallback: StoredFilters = {
      searchQuery: "",
      categoryFilter: "all",
      monthFilter: "all",
      accountFilter: "all",
      uncategorizedOnly: false,
    };
    try {
      const raw = sessionStorage.getItem(FILTERS_KEY);
      if (raw === null) {
        return fallback;
      }
      const parsed = JSON.parse(raw) as Partial<StoredFilters>;
      return {
        searchQuery: typeof parsed.searchQuery === "string" ? parsed.searchQuery : "",
        categoryFilter: typeof parsed.categoryFilter === "string" ? parsed.categoryFilter : "all",
        monthFilter: typeof parsed.monthFilter === "string" ? parsed.monthFilter : "all",
        accountFilter: typeof parsed.accountFilter === "string" ? parsed.accountFilter : "all",
        uncategorizedOnly: parsed.uncategorizedOnly === true,
      };
    } catch {
      return fallback;
    }
  }

  const initial = readStoredFilters();
  let searchQuery = $state(initial.searchQuery);
  let categoryFilter = $state(initial.categoryFilter);
  let monthFilter = $state(initial.monthFilter);
  let accountFilter = $state(initial.accountFilter);
  let uncategorizedOnly = $state(initial.uncategorizedOnly);
  let page = $state(1);

  $effect(() => {
    const payload: StoredFilters = {
      searchQuery,
      categoryFilter,
      monthFilter,
      accountFilter,
      uncategorizedOnly,
    };
    sessionStorage.setItem(FILTERS_KEY, JSON.stringify(payload));
  });

  $effect(() => {
    if (
      accountFilter !== "all" &&
      !ledger.activeAccounts.some((account) => account.id === accountFilter)
    ) {
      accountFilter = "all";
    }
  });

  $effect(() => {
    searchQuery;
    categoryFilter;
    monthFilter;
    accountFilter;
    uncategorizedOnly;
    page = 1;
  });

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

  const paged = $derived(paginate(filtered, page, PAGE_SIZE));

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
    description="Search and filter reviewed transactions. Filters persist for this browser tab."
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
      {#each paged.items as row (row.id)}
        <TransactionRow
          {row}
          accountName={ledger.accountName(row.accountId)}
          showCategoryPicker
          linkAccount
          onCategoryChange={(categoryId) => void ledger.setCategory(row.id, categoryId)}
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
