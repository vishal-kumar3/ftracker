<script lang="ts">
  import { buildCardStack } from "../analytics/cardMetrics";
  import { formatInrMajor, formatOccurredAt } from "../format/money";
  import { hrefFor } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import EmptyState from "./EmptyState.svelte";

  const rows = $derived(
    buildCardStack(ledger.activeAccounts, ledger.activeStatements, ledger.activeRows)
  );
  const needsSetup = $derived(ledger.needsSetupAccounts);
</script>

<section>
  <header>
    <h1>Cards</h1>
    <p>Accounts, utilization, due dates, and estimated rewards.</p>
  </header>

  {#if needsSetup.length > 0}
    <div class="needs" role="region" aria-label="Cards that need setup">
      <h2>Needs setup</h2>
      <p class="hint">New cards from bank alerts — give them a name to finish setup.</p>
      <ul>
        {#each needsSetup as account (account.id)}
          <li>
            <span>{account.displayName}</span>
            <a href={hrefFor({ name: "card", accountId: account.id })}>Set up</a>
          </li>
        {/each}
      </ul>
    </div>
  {/if}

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
          <a class="card-link" href={hrefFor({ name: "card", accountId: row.account.id })}>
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
          </a>
        </li>
      {/each}
    </ul>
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

  header p {
    margin: 0;
    color: var(--brand-on-surface-variant);
  }

  .needs {
    margin-bottom: calc(var(--space) * 3);
    padding: calc(var(--space) * 2);
    border: 1px solid color-mix(in srgb, var(--warning, #b8860b) 35%, transparent);
    border-radius: 4px;
    background: color-mix(in srgb, var(--warning, #b8860b) 8%, transparent);
  }

  .needs h2 {
    margin: 0 0 var(--space);
    font-size: 1rem;
  }

  .hint {
    margin: 0 0 calc(var(--space) * 1.5);
    color: var(--brand-on-surface-variant);
    font-size: 0.9rem;
  }

  .needs ul {
    list-style: none;
    margin: 0;
    padding: 0;
    display: grid;
    gap: var(--space);
  }

  .needs li {
    display: flex;
    justify-content: space-between;
    gap: var(--space);
    align-items: center;
  }

  .needs a {
    color: var(--brand-primary);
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

  .card-link {
    display: block;
    color: inherit;
    text-decoration: none;
  }

  .card-link:hover .title strong {
    color: var(--brand-primary);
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
