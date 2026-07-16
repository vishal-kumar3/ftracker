<script lang="ts">
  import {
    budgetExceptions,
    categoryBurns,
    categoryTakeaway,
    currentMonthBounds,
    monthlyBurn,
    monthlySpendSeries,
    percentChange,
    previousMonthBounds,
    projectedMonthSpend,
    sumSpendByCategory,
    type CategoryBurn,
    type MonthSpend,
  } from "../analytics/aggregates";
  import { buildDueTimeline, countNeedsAttentionDues } from "../analytics/dueTimeline";
  import { loadBudgets, totalBudgetMinor } from "../budgets/categoryBudgets";
  import { labelCategory } from "../categories";
  import { formatDateOnly, formatInrMajor } from "../format/money";
  import { hrefFor } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import BurnTable from "./BurnTable.svelte";
  import ChartPanel from "./ChartPanel.svelte";
  import EmptyState from "./EmptyState.svelte";
  import MonthlySpendChart from "./MonthlySpendChart.svelte";
  import OverviewCards from "./OverviewCards.svelte";
  import PageHeader from "./PageHeader.svelte";
  import TransactionRow from "./TransactionRow.svelte";

  const now = new Date();
  const current = currentMonthBounds(now);
  const previous = previousMonthBounds(now);

  const budgets = $derived(loadBudgets());
  const spendThisMonth = $derived(monthlyBurn(ledger.activeRows, current.startMs, current.endMs));
  const spendPrevMonth = $derived(monthlyBurn(ledger.activeRows, previous.startMs, previous.endMs));
  const change = $derived(percentChange(spendThisMonth, spendPrevMonth));
  const budgetTotal = $derived(totalBudgetMinor(budgets));
  const spends = $derived(sumSpendByCategory(ledger.activeRows, current.startMs, current.endMs));
  const burns = $derived(
    categoryBurns(spends, budgets, now, now.getFullYear(), now.getMonth())
  );
  const exceptions = $derived(budgetExceptions(burns));
  const takeaway = $derived(categoryTakeaway(spends));
  const monthSeries = $derived(monthlySpendSeries(ledger.activeRows, now, 6));
  const projected = $derived(
    projectedMonthSpend(spendThisMonth, now, now.getFullYear(), now.getMonth())
  );
  const recent = $derived(ledger.activeRows.slice(0, 8));
  const monthTakeaway = $derived(peakMonthTakeaway(monthSeries));
  const needsApprovalCount = $derived(ledger.needsApprovalAccounts.length);
  const dueGroups = $derived(buildDueTimeline(ledger.activeStatements, ledger.activeAccounts));
  const dueAttentionCount = $derived(countNeedsAttentionDues(dueGroups));
  const nextDueItem = $derived(
    dueGroups.find((group) => group.id === "overdue" || group.id === "due_soon")?.items[0] ?? null
  );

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
    const name: string = labelCategory(row.categoryId);
    const spent: string = formatInrMajor(row.spentMinor);
    const budget: string = formatInrMajor(row.budgetMinor ?? 0);
    if (row.status === "over" && row.remainingMinor !== null) {
      return `${name}: ${spent} of ${budget} — over by ${formatInrMajor(Math.abs(row.remainingMinor))}.`;
    }
    const pace: string = formatInrMajor(
      projectedMonthSpend(row.spentMinor, now, now.getFullYear(), now.getMonth())
    );
    return `${name}: ${spent} of ${budget} — at risk (pace ${pace}).`;
  }

  function momCopy(): string {
    if (change === null) {
      return "No prior-month spend to compare.";
    }
    if (change === 0) {
      return "Same as last month.";
    }
    if (change > 0) {
      return `${change}% higher than last month.`;
    }
    return `${Math.abs(change)}% lower than last month.`;
  }
</script>

<section>
  <PageHeader
    title="Overview"
    description="This month’s spend, cards, and anything that needs a decision."
  />

  <header class="hero panel">
    {#if budgetTotal > 0}
      <p class="label">This month’s spend vs budget</p>
      <p class="metric tabular">
        {formatInrMajor(spendThisMonth)} / {formatInrMajor(budgetTotal)}
      </p>
      <p class="compare">
        {#if spendThisMonth > budgetTotal}
          Over by {formatInrMajor(spendThisMonth - budgetTotal)}. {momCopy()}
        {:else}
          {formatInrMajor(budgetTotal - spendThisMonth)} remaining. {momCopy()}
        {/if}
      </p>
      {#if projected > budgetTotal && spendThisMonth <= budgetTotal}
        <p class="pace">On pace for {formatInrMajor(projected)} by month end.</p>
      {/if}
    {:else}
      <p class="label">This month’s spend</p>
      <p class="metric tabular">{formatInrMajor(spendThisMonth)}</p>
      <p class="compare">{momCopy()}</p>
      <p class="cta">
        <a class="link" href={hrefFor({ name: "budgets" })}>Set category budgets to track burn.</a>
      </p>
    {/if}
  </header>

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
              {formatInrMajor(nextDueItem.outstandingMinor)} by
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

  <div class="section-block insights">
    <ChartPanel title="Category distribution" {takeaway} {spends} />
    <MonthlySpendChart series={monthSeries} takeaway={monthTakeaway} />
  </div>

  <section class="section-block">
    <div class="recent-head">
      <h2 class="section-title">Recent transactions</h2>
      {#if recent.length > 0}
        <a class="btn btn-ghost" href={hrefFor({ name: "ledger" })}>Open ledger</a>
      {/if}
    </div>
    {#if recent.length === 0}
      <EmptyState
        title="No reviewed transactions yet"
        body="Approve transactions on the phone, then refresh this dashboard."
        actionLabel="Refresh"
        onAction={() => void ledger.refresh()}
      />
    {:else}
      <div class="list-stack panel list">
        {#each recent as row (row.id)}
          <TransactionRow {row} />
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
    color: var(--brand-on-surface-variant);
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
    color: var(--brand-on-surface-variant);
  }

  .link {
    color: var(--brand-primary);
    text-decoration: underline;
  }

  .setup-cta {
    margin: 0 0 calc(var(--space) * 3);
  }

  .setup-cta a {
    color: var(--brand-primary);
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
    border-bottom: 1px solid var(--border);
  }

  .exceptions li:last-child {
    border-bottom: none;
    padding-bottom: 0;
  }

  .exceptions li:first-child {
    padding-top: 0;
  }

  .exceptions li.over {
    color: var(--danger);
  }

  .exceptions li.at-risk {
    color: var(--warning);
  }

  .exceptions a {
    color: inherit;
    text-decoration: none;
  }

  .exceptions a:hover {
    text-decoration: underline;
  }

  .insights {
    display: grid;
    gap: calc(var(--space) * 1.5);
    grid-template-columns: repeat(auto-fit, minmax(18rem, 1fr));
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
    padding-top: calc(var(--space) * 0.5);
    padding-bottom: calc(var(--space) * 0.5);
  }
</style>
