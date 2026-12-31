<script lang="ts">
  import {
    budgetExceptions,
    categoryBurns,
    categoryTakeaway,
    currentMonthBounds,
    excludedDuplicates,
    istYearMonth,
    monthlyBurn,
    monthlySpendSeries,
    percentChange,
    projectedMonthSpend,
    positiveCategorySpends,
    sumSpendByCategory,
    type CategoryBurn,
    type MonthSpend,
  } from "../analytics/aggregates";
  import {
    applyDashboardFilters,
    previousEqualRange,
    resolveDateBounds,
    sumPeriodTotals,
    topMerchantsByDebit,
    uniqueMerchantNames,
  } from "../analytics/dashboardFilters";
  import { buildDueTimeline, countNeedsAttentionDues } from "../analytics/dueTimeline";
  import { loadBudgets, totalBudgetMinor } from "../budgets/categoryBudgets";
  import { catalogOptions, labelCategory } from "../categories";
  import { formatDateOnly, formatInrMajor } from "../format/money";
  import { hrefFor } from "../router";
  import { dashboardFilters } from "../store/dashboardFilters.svelte";
  import { ledger } from "../store/ledger.svelte";
  import { spendChoice } from "../store/spendChoice.svelte";
  import BurnTable from "./BurnTable.svelte";
  import BridgeCard from "./BridgeCard.svelte";
  import InsightStrip from "./InsightStrip.svelte";
  import ComparisonCard from "./ComparisonCard.svelte";
  import ChartPanel from "./ChartPanel.svelte";
  import EmptyState from "./EmptyState.svelte";
  import FilterBar from "./FilterBar.svelte";
  import MonthlySpendChart from "./MonthlySpendChart.svelte";
  import OverviewCards from "./OverviewCards.svelte";
  import PageHeader from "./PageHeader.svelte";
  import PeriodSummary from "./PeriodSummary.svelte";
  import TransactionRow from "./TransactionRow.svelte";

  const now = new Date();
  const istNow = istYearMonth(now);
  const fallbackMonth = currentMonthBounds(now);

  // ponytail: browser copy of budgets, refreshed from the phone only when BudgetsView opens; load them on sync if this lags.
  const budgets = $derived(loadBudgets());
  const merchants = $derived(uniqueMerchantNames(ledger.activeRows));
  const filteredRows = $derived(
    applyDashboardFilters(ledger.activeRows, dashboardFilters.filters)
  );

  const bounds = $derived.by(() => {
    const resolved = resolveDateBounds(dashboardFilters.filters);
    return {
      startMs: resolved.startMs ?? fallbackMonth.startMs,
      endMs: resolved.endMs ?? fallbackMonth.endMs,
      usingFallback:
        resolved.startMs === null &&
        resolved.endMs === null &&
        !dashboardFilters.filters.dateFrom &&
        !dashboardFilters.filters.dateTo,
    };
  });

  const periodRows = $derived(
    filteredRows.filter(
      (row) => row.occurredAtEpochMs >= bounds.startMs && row.occurredAtEpochMs < bounds.endMs
    )
  );

  const totals = $derived(sumPeriodTotals(periodRows));
  const spendThisPeriod = $derived(monthlyBurn(filteredRows, bounds.startMs, bounds.endMs, spendChoice.choice.hideInvestments));
  const excluded = $derived(excludedDuplicates(filteredRows, bounds.startMs, bounds.endMs));

  const compareRange = $derived(
    dashboardFilters.filters.dateFrom && dashboardFilters.filters.dateTo
      ? previousEqualRange(dashboardFilters.filters.dateFrom, dashboardFilters.filters.dateTo)
      : null
  );
  const compareSpend = $derived.by(() => {
    if (compareRange === null) {
      return null;
    }
    const prevFilters = {
      ...dashboardFilters.filters,
      dateFrom: compareRange.dateFrom,
      dateTo: compareRange.dateTo,
    };
    const prevRows = applyDashboardFilters(ledger.activeRows, prevFilters);
    const prevBounds = resolveDateBounds(prevFilters);
    if (prevBounds.startMs === null || prevBounds.endMs === null) {
      return null;
    }
    return monthlyBurn(prevRows, prevBounds.startMs, prevBounds.endMs, spendChoice.choice.hideInvestments);
  });
  const change = $derived(
    compareSpend === null ? null : percentChange(spendThisPeriod, compareSpend)
  );

  const budgetTotal = $derived(totalBudgetMinor(budgets));
  const spends = $derived(sumSpendByCategory(filteredRows, bounds.startMs, bounds.endMs, spendChoice.choice.hideInvestments));
  const burns = $derived(
    categoryBurns(spends, budgets, now, istNow.year, istNow.monthIndex)
  );
  const exceptions = $derived(budgetExceptions(burns));
  const takeaway = $derived(categoryTakeaway(spends));
  const chartSpends = $derived(positiveCategorySpends(spends));
  const monthSeries = $derived(monthlySpendSeries(filteredRows, now, 6));
  const projected = $derived(
    bounds.usingFallback
      ? projectedMonthSpend(spendThisPeriod, now, istNow.year, istNow.monthIndex)
      : spendThisPeriod
  );
  const recent = $derived(
    [...filteredRows].sort((a, b) => b.occurredAtEpochMs - a.occurredAtEpochMs).slice(0, 8)
  );
  const topMerchants = $derived(topMerchantsByDebit(periodRows, 8));
  const monthTakeaway = $derived(peakMonthTakeaway(monthSeries));
  const needsApprovalCount = $derived(ledger.needsApprovalAccounts.length);
  const dueGroups = $derived(buildDueTimeline(ledger.activeStatements, ledger.activeAccounts));
  const dueAttentionCount = $derived(countNeedsAttentionDues(dueGroups));
  const nextDueItem = $derived(
    dueGroups.find((group) => group.id === "overdue" || group.id === "due_soon")?.items[0] ?? null
  );

  const periodLabel = $derived.by(() => {
    if (bounds.usingFallback) {
      return "This month";
    }
    const from = dashboardFilters.filters.dateFrom || "…";
    const to = dashboardFilters.filters.dateTo || "…";
    return `${from} → ${to}`;
  });

  function peakMonthTakeaway(series: readonly MonthSpend[]): string {
    if (series.length === 0) {
      return "No debit spend in the last 6 months.";
    }
    const peak: MonthSpend = series.reduce((best, item) =>
      item.amountMinor > best.amountMinor ? item : best
    );
    if (peak.amountMinor === 0) {
      return "No debit spend in the last 6 months.";
    }
    return `Highest month: ${peak.label} at ${formatInrMajor(peak.amountMinor)}.`;
  }

  function exceptionCopy(row: CategoryBurn): string {
    const name: string = labelCategory(row.categoryId, ledger.categories);
    const spent: string = formatInrMajor(row.spentMinor);
    const budget: string = formatInrMajor(row.budgetMinor ?? 0);
    if (row.status === "over" && row.remainingMinor !== null) {
      return `${name}: ${spent} of ${budget} — over by ${formatInrMajor(Math.abs(row.remainingMinor))}.`;
    }
    const pace: string = formatInrMajor(
      projectedMonthSpend(row.spentMinor, now, istNow.year, istNow.monthIndex)
    );
    return `${name}: ${spent} of ${budget} — at risk (pace ${pace}).`;
  }

  function momCopy(): string {
    if (change === null) {
      return compareRange === null
        ? "Pick a date range to compare with the previous equal period."
        : "No prior-period spend to compare.";
    }
    if (change === 0) {
      return "Same debit spend as the previous equal period.";
    }
    if (change > 0) {
      return `${change}% higher debit spend than the previous equal period.`;
    }
    return `${Math.abs(change)}% lower debit spend than the previous equal period.`;
  }
</script>

<section>
  <PageHeader
    title="Overview"
    description="Filter by accounts, dates, and merchants — totals, trends, and burn update with the selection."
  />

  <FilterBar
    filters={dashboardFilters.filters}
    accounts={ledger.activeAccounts}
    {merchants}
    resultCount={filteredRows.length}
    categoryOptions={catalogOptions(ledger.categories)}
    onChange={(next) => dashboardFilters.setFilters(next)}
    onClear={() => dashboardFilters.clear()}
  />

  <PeriodSummary
    {totals}
    compareLabel={compareRange ? "vs prior period" : null}
    comparePercent={change}
    {topMerchants}
  />

  <header class="hero panel">
    {#if budgetTotal > 0 && bounds.usingFallback}
      <p class="label">{periodLabel}’s spend vs budget</p>
      <p class="metric tabular">
        {formatInrMajor(spendThisPeriod)} / {formatInrMajor(budgetTotal)}
      </p>
      <p class="compare">
        {#if spendThisPeriod > budgetTotal}
          Over by {formatInrMajor(spendThisPeriod - budgetTotal)}. {momCopy()}
        {:else}
          {formatInrMajor(budgetTotal - spendThisPeriod)} remaining. {momCopy()}
        {/if}
      </p>
      {#if projected > budgetTotal && spendThisPeriod <= budgetTotal}
        <p class="pace">On pace for {formatInrMajor(projected)} by month end.</p>
      {/if}
    {:else}
      <p class="label">{periodLabel} debit spend</p>
      <p class="metric tabular">{formatInrMajor(spendThisPeriod)}</p>
      <p class="compare">{momCopy()}</p>
      {#if bounds.usingFallback}
        <p class="cta">
          <a class="link" href={hrefFor({ name: "organise", tab: "budgets" })}>Set category budgets to track burn.</a>
        </p>
      {/if}
    {/if}
    {#if excluded.count > 0}
      <p class="compare">
        Not counted: {excluded.count} possible duplicate{excluded.count === 1 ? "" : "s"} ({formatInrMajor(excluded.amountMinor)})
      </p>
    {/if}
  </header>

  <InsightStrip
    rows={ledger.activeRows}
    accounts={ledger.activeAccounts}
    statements={ledger.activeStatements}
    {budgets}
    catalog={ledger.categories}
    choice={spendChoice.choice}
    nowMs={now.getTime()}
    onSetTags={(id, note, tags) => void ledger.setAnnotations(id, note, tags)}
    onSetCategory={(id, categoryId) => void ledger.setCategory(id, categoryId)}
  />

  <BridgeCard
    rows={ledger.activeRows}
    accounts={ledger.activeAccounts}
    statements={ledger.activeStatements}
    choice={spendChoice.choice}
    nowMs={now.getTime()}
    onChange={(next) => spendChoice.set(next)}
    onSetTags={(id, note, tags) => void ledger.setAnnotations(id, note, tags)}
  />

  <ComparisonCard
    rows={ledger.activeRows}
    accounts={ledger.activeAccounts}
    statements={ledger.activeStatements}
    choice={spendChoice.choice}
    catalog={ledger.categories}
    nowMs={now.getTime()}
    onChange={(next) => spendChoice.set(next)}
  />

  {#if needsApprovalCount > 0}
    <p class="setup-cta panel">
      <a href={hrefFor({ name: "cards" })}>
        {needsApprovalCount} new card{needsApprovalCount === 1 ? "" : "s"} need approval
      </a>
    </p>
  {/if}

  {#if dueAttentionCount > 0 || exceptions.length > 0}
    <section class="section-block exceptions panel">
      <h2 class="section-title">Needs attention</h2>
      <ul>
        {#if nextDueItem !== null}
          <li class:over={nextDueItem.group === "overdue"} class:at-risk={nextDueItem.group === "due_soon"}>
            <a href={hrefFor({ name: "cards" })}>
              {dueAttentionCount} statement{dueAttentionCount === 1 ? "" : "s"} overdue or due soon.
              Next: {nextDueItem.account?.displayName ?? "Card"} ·
              {formatInrMajor(nextDueItem.outstandingMinor)}
              {nextDueItem.group === "overdue" ? "· Overdue · was due" : "by"}
              {formatDateOnly(nextDueItem.statement.dueDateEpochMs)}.
            </a>
          </li>
        {/if}
        {#each exceptions as row (row.categoryId)}
          <li class:over={row.status === "over"} class:at-risk={row.status === "at_risk"}>
            {exceptionCopy(row)}
          </li>
        {/each}
      </ul>
    </section>
  {/if}

  <OverviewCards />

  <div class="section-block">
    <BurnTable {burns} />
  </div>

  <div class="section-block insights responsive-grid responsive-grid--insights">
    <ChartPanel title="Category distribution" {takeaway} spends={chartSpends} />
    <MonthlySpendChart series={monthSeries} takeaway={monthTakeaway} />
  </div>

  <section class="section-block">
    <div class="recent-head">
      <h2 class="section-title">Matching transactions</h2>
      {#if recent.length > 0}
        <a class="btn btn-ghost" href={hrefFor({ name: "ledger" })}>Open ledger</a>
      {/if}
    </div>
    {#if recent.length === 0}
      <EmptyState
        title="No matching transactions"
        body="Widen filters or refresh after approving more on the phone."
        actionLabel="Clear filters"
        onAction={() => dashboardFilters.clear()}
      />
    {:else}
      <div class="list-stack panel list">
        {#each recent as row (row.id)}
          <TransactionRow {row} accountName={ledger.accountName(row.accountId)} />
        {/each}
      </div>
    {/if}
  </section>
</section>

<style>
  .hero {
    margin-bottom: calc(var(--space) * 3);
  }

  .label {
    margin: 0 0 var(--space);
    color: var(--c-text-secondary);
    font-size: 0.9rem;
  }

  .metric {
    margin: 0;
    font-size: clamp(1.75rem, 4vw, 2.35rem);
    font-weight: 600;
    letter-spacing: -0.03em;
  }

  .compare,
  .pace,
  .cta {
    margin: var(--space) 0 0;
    color: var(--c-text-secondary);
  }

  .link {
    color: var(--c-accent-default);
    text-decoration: underline;
  }

  .setup-cta {
    margin: 0 0 calc(var(--space) * 3);
  }

  .setup-cta a {
    color: var(--c-accent-default);
    text-decoration: none;
    font-weight: 500;
  }

  .setup-cta a:hover {
    text-decoration: underline;
  }

  .exceptions ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }

  .exceptions li {
    padding: calc(var(--space) * 1.25) 0;
    border-bottom: 1px solid var(--c-border-subtle);
  }

  .exceptions li:last-child {
    border-bottom: none;
    padding-bottom: 0;
  }

  .exceptions li:first-child {
    padding-top: 0;
  }

  .exceptions li.over {
    color: var(--c-status-overdue);
  }

  .exceptions li.at-risk {
    color: var(--c-status-warning);
  }

  .exceptions a {
    color: inherit;
    text-decoration: none;
  }

  .exceptions a:hover {
    text-decoration: underline;
  }

  .insights {
    align-items: start;
  }

  .recent-head {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space);
    justify-content: space-between;
    align-items: center;
    margin-bottom: calc(var(--space) * 1.5);
  }

  .recent-head .section-title {
    margin: 0;
  }

  .list {
    padding: calc(var(--space) * 0.5) calc(var(--space) * 2);
  }
</style>
