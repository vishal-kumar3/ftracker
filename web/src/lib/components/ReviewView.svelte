<script lang="ts">
  import { navigate } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import EmptyState from "./EmptyState.svelte";
  import PageHeader from "./PageHeader.svelte";
  import TransactionRow from "./TransactionRow.svelte";

  let isApplyingRules = $state(false);
  const description: string = $derived(
    `${ledger.pendingReview.length} transaction${ledger.pendingReview.length === 1 ? "" : "s"} from approved cards still need a category. Categorize here with undo, or apply merchant rules.`
  );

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
  <PageHeader title="Review" {description}>
    {#snippet actions()}
      {#if ledger.pendingReview.length > 0}
        <button
          type="button"
          class="btn btn-secondary"
          disabled={isApplyingRules}
          onclick={() => void onApplyRules()}
        >
          {isApplyingRules ? "Applying rules…" : "Apply merchant rules"}
        </button>
      {/if}
    {/snippet}
  </PageHeader>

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
    <div class="list-stack panel list">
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
  .list {
    padding-top: calc(var(--space) * 0.5);
    padding-bottom: calc(var(--space) * 0.5);
  }
</style>
