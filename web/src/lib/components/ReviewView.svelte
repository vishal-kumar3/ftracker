<script lang="ts">
  import { navigate } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import EmptyState from "./EmptyState.svelte";
  import TransactionRow from "./TransactionRow.svelte";
</script>

<section>
  <header>
    <h1>Pending review</h1>
    <p>Reviewed on the phone but still missing a category. Only transactions from approved cards.</p>
  </header>

  {#if ledger.pendingReview.length === 0}
    <EmptyState
      title="Nothing to categorize"
      body="All approved-card transactions have a category, or cards still need approval."
      actionLabel="Go to cards"
      onAction={() => {
        navigate({ name: "cards" });
      }}
    />
  {:else}
    <div class="list">
      {#each ledger.pendingReview as row (row.id)}
        <TransactionRow
          {row}
          accountName={ledger.accountName(row.accountId)}
          showCategoryPicker
          linkAccount
          onCategoryChange={(categoryId) => void ledger.setCategory(row.id, categoryId)}
        />
      {/each}
    </div>
  {/if}
</section>

<style>
  header {
    margin-bottom: calc(var(--space) * 3);
  }

  h1 {
    margin: 0 0 var(--space);
    font-size: 1.4rem;
    font-weight: 600;
  }

  p {
    margin: 0;
    color: var(--brand-on-surface-variant);
  }
</style>
