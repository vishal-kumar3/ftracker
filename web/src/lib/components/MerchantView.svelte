<script lang="ts">
  import { labelCategory } from "../categories";
  import { hrefFor, navigate } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import EmptyState from "./ds/EmptyState.svelte";
  import PageHeader from "./ds/PageHeader.svelte";
  import SpendRow from "./ds/SpendRow.svelte";

  type Props = {
    counterpartyId: string;
  };

  let { counterpartyId }: Props = $props();

  const merchant = $derived(ledger.counterparties.find((item) => item.id === counterpartyId) ?? null);
  const spends = $derived(
    ledger.activeRows.filter((row) => row.counterpartyId === counterpartyId).slice(0, 20),
  );
</script>

{#if merchant === null}
  <EmptyState title="Merchant not found" body="It may have been merged or removed on your phone." actions={backAction} />
{:else}
  <PageHeader
    title={merchant.displayName}
    sub={merchant.defaultCategoryId
      ? `Usually ${labelCategory(merchant.defaultCategoryId, ledger.categories)}`
      : "No default category"}
  />
  <section class="panel">
    <h2>Spends from this merchant</h2>
    {#if spends.length === 0}
      <p class="empty">No approved spends from this merchant yet.</p>
    {:else}
      <ul class="rows">
        {#each spends as row (row.id)}
          <li>
            <SpendRow
              merchant={row.merchantName ?? merchant.displayName}
              sub={`${ledger.accountName(row.accountId) ?? "Cash"}`}
              categoryId={row.categoryId}
              amountMinor={row.amountMinor}
              onopen={() => navigate({ name: "ledger" })}
            />
          </li>
        {/each}
      </ul>
    {/if}
  </section>
{/if}

{#snippet backAction()}
  <a class="back" href={hrefFor({ name: "organise", tab: "merchants" })}>Back to merchants</a>
{/snippet}

<style>
  .panel {
    margin-top: var(--space-24);
    padding: var(--space-8) var(--space-8);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-xl);
    background: var(--v3-surface-1);
    color: var(--v3-text-1);
  }

  h2 {
    margin: var(--space-8) var(--space-8) var(--space-4);
    font: var(--v3-type-label-l);
  }

  .rows {
    margin: 0;
    padding: 0;
    list-style: none;
  }

  .empty {
    margin: var(--space-16);
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }

  .back {
    color: var(--v3-text-1);
    font: var(--v3-type-label-m);
  }
</style>
