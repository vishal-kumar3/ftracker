<script lang="ts">
  import {
    categoryTakeaway,
    currentMonthBounds,
    monthlyBurn,
    percentChange,
    previousMonthBounds,
    sumSpendByCategory,
  } from "../analytics/aggregates";
  import { formatInrMajor } from "../format/money";
  import { ledger } from "../store/ledger.svelte";
  import ChartPanel from "./ChartPanel.svelte";
  import EmptyState from "./EmptyState.svelte";
  import TransactionRow from "./TransactionRow.svelte";

  const now = new Date();
  const current = currentMonthBounds(now);
  const previous = previousMonthBounds(now);

  const spendThisMonth = $derived(monthlyBurn(ledger.activeRows, current.startMs, current.endMs));
  const spendPrevMonth = $derived(monthlyBurn(ledger.activeRows, previous.startMs, previous.endMs));
  const change = $derived(percentChange(spendThisMonth, spendPrevMonth));
  const spends = $derived(sumSpendByCategory(ledger.activeRows, current.startMs, current.endMs));
  const takeaway = $derived(categoryTakeaway(spends));
  const recent = $derived(ledger.activeRows.slice(0, 8));
</script>

<section>
  <header class="hero">
    <p class="label">This month’s spend</p>
    <p class="metric tabular">{formatInrMajor(spendThisMonth)}</p>
    <p class="compare">
      {#if change === null}
        No prior-month spend to compare.
      {:else if change === 0}
        Same as last month.
      {:else if change > 0}
        {change}% higher than last month.
      {:else}
        {Math.abs(change)}% lower than last month.
      {/if}
    </p>
  </header>

  <ChartPanel title="Category distribution" {takeaway} {spends} />

  <h2>Recent transactions</h2>
  {#if recent.length === 0}
    <EmptyState
      title="No reviewed transactions yet"
      body="Approve transactions on the phone, then refresh this dashboard."
      actionLabel="Refresh"
      onAction={() => void ledger.refresh()}
    />
  {:else}
    <div class="list">
      {#each recent as row (row.id)}
        <TransactionRow {row} />
      {/each}
    </div>
  {/if}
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
    font-size: 2.4rem;
    font-weight: 600;
    letter-spacing: -0.03em;
  }

  .compare {
    margin: var(--space) 0 0;
    color: var(--brand-on-surface-variant);
  }

  h2 {
    margin: calc(var(--space) * 4) 0 calc(var(--space) * 2);
    font-size: 1.05rem;
  }
</style>
