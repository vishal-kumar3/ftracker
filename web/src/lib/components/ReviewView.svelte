<script lang="ts">
  import { navigate } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import EmptyState from "./EmptyState.svelte";
  import TransactionRow from "./TransactionRow.svelte";

  let isApplyingRules = $state(false);

  async function onApplyRules(): Promise<void> {
    if (isApplyingRules) {
      return;
    }
    isApplyingRules = true;
    try {
      await ledger.applyMatchingRules({ announce: true });
    } finally {
      isApplyingRules = false;
    }
  }
</script>

<section>
  <header>
    <h1>Pending review</h1>
    <p>
      {ledger.pendingReview.length} transaction{ledger.pendingReview.length === 1 ? "" : "s"} from
      approved cards still need a category. Categorize here with undo, or apply merchant rules.
    </p>
    {#if ledger.pendingReview.length > 0}
      <button type="button" class="rules" disabled={isApplyingRules} onclick={() => void onApplyRules()}>
        {isApplyingRules ? "Applying rules…" : "Apply merchant rules"}
      </button>
    {/if}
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

  .rules {
    margin-top: calc(var(--space) * 1.5);
    padding: calc(var(--space) * 1) calc(var(--space) * 1.5);
    border: 1px solid var(--border);
    border-radius: 4px;
    background: var(--brand-surface);
    color: inherit;
    font: inherit;
    cursor: pointer;
  }

  .rules:disabled {
    opacity: 0.6;
    cursor: default;
  }

  .list {
    display: grid;
  }
</style>
