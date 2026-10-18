<script lang="ts">
  import type { MerchantSpend, PeriodTotals } from "../analytics/dashboardFilters";
  import { formatInrMajor } from "../format/money";

  type Props = {
    totals: PeriodTotals;
    compareLabel?: string | null;
    comparePercent?: number | null;
    topMerchants?: MerchantSpend[];
  };

  let {
    totals,
    compareLabel = null,
    comparePercent = null,
    topMerchants = [],
  }: Props = $props();

  function compareCopy(): string {
    if (compareLabel === null || comparePercent === null) {
      return "";
    }
    if (comparePercent === 0) {
      return `${compareLabel}: same spend.`;
    }
    if (comparePercent > 0) {
      return `${compareLabel}: ${comparePercent}% higher debit spend.`;
    }
    return `${compareLabel}: ${Math.abs(comparePercent)}% lower debit spend.`;
  }
</script>

<section class="summary panel" aria-label="Period totals">
  <div class="grid">
    <div>
      <p class="label">Debits</p>
      <p class="value tabular">{formatInrMajor(totals.debitMinor)}</p>
      <p class="meta">{totals.debitCount} txn</p>
    </div>
    <div>
      <p class="label">Credits</p>
      <p class="value tabular">{formatInrMajor(totals.creditMinor)}</p>
      <p class="meta">{totals.creditCount} txn</p>
    </div>
    <div>
      <p class="label">Net</p>
      <p class="value tabular" class:pos={totals.netMinor > 0} class:neg={totals.netMinor < 0}>
        {formatInrMajor(totals.netMinor)}
      </p>
      <p class="meta">{totals.totalCount} total</p>
    </div>
  </div>
  {#if compareLabel !== null && comparePercent !== null}
    <p class="compare">{compareCopy()}</p>
  {/if}
  {#if topMerchants.length > 0}
    <div class="merchants">
      <h3 class="section-title">Top merchants</h3>
      <ul>
        {#each topMerchants as row (row.merchantName)}
          <li>
            <span class="name">{row.merchantName}</span>
            <span class="amt tabular">{formatInrMajor(row.amountMinor)}</span>
            <span class="meta">{row.count}×</span>
          </li>
        {/each}
      </ul>
    </div>
  {/if}
</section>

<style>
  .summary {
    margin-bottom: calc(var(--space) * 2.5);
  }

  .grid {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: calc(var(--space) * 2);
  }

  .label {
    margin: 0 0 var(--space);
    color: var(--c-text-secondary);
    font-size: 0.85rem;
  }

  .value {
    margin: 0;
    font-size: 1.25rem;
    font-weight: 600;
  }

  .value.pos {
    color: var(--c-status-success);
  }

  .value.neg {
    color: var(--c-status-overdue);
  }

  .meta {
    margin: calc(var(--space) * 0.5) 0 0;
    color: var(--c-text-secondary);
    font-size: 0.8rem;
  }

  .compare {
    margin: calc(var(--space) * 1.5) 0 0;
    color: var(--c-text-secondary);
    font-size: 0.9rem;
  }

  .merchants {
    margin-top: calc(var(--space) * 2);
    padding-top: calc(var(--space) * 1.5);
    border-top: 1px solid var(--c-border-subtle);
  }

  .merchants .section-title {
    margin: 0 0 calc(var(--space) * 1);
    font-size: 0.95rem;
  }

  .merchants ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }

  .merchants li {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto auto;
    gap: var(--space);
    align-items: baseline;
    padding: calc(var(--space) * 0.75) 0;
    border-bottom: 1px solid var(--c-border-subtle);
    font-size: 0.9rem;
  }

  .merchants li:last-child {
    border-bottom: none;
  }

  .name {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .amt {
    font-weight: 500;
  }

  @media (max-width: 640px) {
    .grid {
      grid-template-columns: 1fr;
    }
  }
</style>
