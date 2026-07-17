<script lang="ts">
  import {
    buildCardStack,
    totalOutstandingMinor,
    type CardStackRow,
  } from "../analytics/cardMetrics";
  import { formatInrMajor } from "../format/money";
  import { hrefFor, navigate } from "../router";
  import { dashboardFilters } from "../store/dashboardFilters.svelte";
  import { ledger } from "../store/ledger.svelte";
  import CardStackTile from "./CardStackTile.svelte";
  import EmptyState from "./EmptyState.svelte";

  const scopedAccounts = $derived.by(() => {
    const selected: string[] = dashboardFilters.filters.accountIds;
    if (selected.length === 0) {
      return ledger.approvedAccounts;
    }
    const allow = new Set(selected);
    return ledger.approvedAccounts.filter((account) => allow.has(account.id));
  });

  const rows: CardStackRow[] = $derived(
    buildCardStack(scopedAccounts, ledger.activeStatements, ledger.activeRows)
  );
  const totalDue: number = $derived(totalOutstandingMinor(rows));
  const cardsWithDue: number = $derived(
    rows.filter((row) => row.outstandingMinor !== null && row.outstandingMinor > 0).length
  );
</script>

<section class="section-block" aria-labelledby="overview-cards-heading">
  <div class="head">
    <div>
      <h2 id="overview-cards-heading" class="section-title">Cards</h2>
      {#if rows.length > 0}
        <p class="section-hint">
          {#if totalDue > 0}
            {formatInrMajor(totalDue)} outstanding across {cardsWithDue} card{cardsWithDue === 1
              ? ""
              : "s"}. Cards needing attention appear first.
          {:else}
            Limit, usage, billing, and due dates at a glance.
          {/if}
        </p>
      {/if}
    </div>
    <a class="btn btn-ghost" href={hrefFor({ name: "cards" })}>Manage cards</a>
  </div>

  {#if rows.length === 0}
    <EmptyState
      title="No cards on the dashboard yet"
      body="Approve or add a card to see limit, usage, and billing here."
      actionLabel="Go to cards"
      onAction={() => navigate({ name: "cards" })}
    />
  {:else}
    <ul class="grid responsive-grid">
      {#each rows as row (row.account.id)}
        <li>
          <CardStackTile {row} />
        </li>
      {/each}
    </ul>
  {/if}
</section>

<style>
  .head {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space);
    justify-content: space-between;
    align-items: flex-start;
    margin-bottom: calc(var(--space) * 1.5);
  }

  .head .section-title {
    margin: 0 0 calc(var(--space) * 0.5);
  }

  .head .section-hint {
    margin: 0;
  }

  .grid {
    list-style: none;
    margin: 0;
    padding: 0;
  }
</style>
