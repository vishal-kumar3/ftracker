<script lang="ts">
  import { buildCardStack } from "../analytics/cardMetrics";
  import { formatInrMajor, formatOccurredAt } from "../format/money";
  import { ledger } from "../store/ledger.svelte";
  import EmptyState from "./EmptyState.svelte";

  const rows = $derived(
    buildCardStack(ledger.activeAccounts, ledger.activeStatements, ledger.activeRows)
  );
</script>

<section>
  <header>
    <h1>Cards</h1>
    <p>Accounts, utilization, due dates, and estimated rewards.</p>
  </header>

  {#if rows.length === 0}
    <EmptyState
      title="No accounts yet"
      body="Approve transactions with card or account digits on the phone, then refresh."
      actionLabel="Refresh"
      onAction={() => void ledger.refresh()}
    />
  {:else}
    <ul class="stack">
      {#each rows as row (row.account.id)}
        <li>
          <div class="title">
            <strong>{row.account.displayName}</strong>
            <span class="kind">{row.account.kind.replaceAll("_", " ")}</span>
          </div>
          <dl>
            {#if row.outstandingMinor !== null}
              <div>
                <dt>Outstanding</dt>
                <dd>{formatInrMajor(row.outstandingMinor)}</dd>
              </div>
            {/if}
            {#if row.utilizationPct !== null}
              <div>
                <dt>Utilization</dt>
                <dd>{row.utilizationPct}%</dd>
              </div>
            {/if}
            {#if row.nextDueEpochMs !== null}
              <div>
                <dt>Next due</dt>
                <dd>{formatOccurredAt(row.nextDueEpochMs)} · {row.nextDueStatus}</dd>
              </div>
            {/if}
            <div>
              <dt>Est. rewards MTD</dt>
              <dd>{formatInrMajor(row.estimatedRewardsMtdMinor)}</dd>
            </div>
          </dl>
          {#if row.utilizationPct !== null}
            <div
              class="bar"
              role="meter"
              aria-valuemin="0"
              aria-valuemax="100"
              aria-valuenow={row.utilizationPct}
              aria-label="Credit utilization"
            >
              <span style={`width: ${Math.min(100, row.utilizationPct)}%`}></span>
            </div>
          {/if}
        </li>
      {/each}
    </ul>
  {/if}
</section>

<style>
  header {
    margin-bottom: calc(var(--space) * 2);
  }

  .stack {
    list-style: none;
    margin: 0;
    padding: 0;
    display: grid;
    gap: calc(var(--space) * 2);
  }

  li {
    padding-bottom: calc(var(--space) * 2);
    border-bottom: 1px solid var(--border);
  }

  .title {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space);
    align-items: baseline;
  }

  .kind {
    color: var(--brand-on-surface-variant);
    font-size: 0.85rem;
    text-transform: lowercase;
  }

  dl {
    display: grid;
    gap: var(--space);
    margin: calc(var(--space) * 1.5) 0;
    grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
  }

  dt {
    color: var(--brand-on-surface-variant);
    font-size: 0.8rem;
  }

  dd {
    margin: 0;
    font-variant-numeric: tabular-nums;
  }

  .bar {
    height: 6px;
    background: var(--border);
    border-radius: 2px;
    overflow: hidden;
  }

  .bar span {
    display: block;
    height: 100%;
    background: var(--brand-primary, #3b5bdb);
  }
</style>
