<script lang="ts">
  import type { SyncTransaction } from "../api/types";
  import { navigate } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import { paginate } from "../ui/paginate";
  import EmptyState from "./EmptyState.svelte";
  import PageHeader from "./PageHeader.svelte";
  import PaginationBar from "./PaginationBar.svelte";
  import TransactionRow from "./TransactionRow.svelte";

  type ReviewGroup = {
    key: string;
    label: string;
    rows: SyncTransaction[];
  };

  const PAGE_SIZE = 15;

  let isApplyingRules = $state(false);
  let pagesByGroup: Record<string, number> = $state({});
  const description: string = $derived(
    `${ledger.pendingReview.length} transaction${ledger.pendingReview.length === 1 ? "" : "s"} from approved cards still need a category. Categorize here with undo, or apply merchant rules.`
  );

  const groups: ReviewGroup[] = $derived.by(() => {
    const byKey = new Map<string, ReviewGroup>();
    for (const row of ledger.pendingReview) {
      const key: string = row.accountId ?? "unassigned";
      const existing = byKey.get(key);
      if (existing !== undefined) {
        existing.rows.push(row);
        continue;
      }
      byKey.set(key, {
        key,
        label: ledger.accountName(row.accountId) ?? "Unassigned account",
        rows: [row],
      });
    }
    return [...byKey.values()].sort((a, b) => a.label.localeCompare(b.label));
  });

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
    <div class="groups">
      {#each groups as group (group.key)}
        {@const paged = paginate(group.rows, pagesByGroup[group.key] ?? 1, PAGE_SIZE)}
        <section class="group" aria-labelledby={`review-${group.key}`}>
          <div class="group-head">
            <h2 id={`review-${group.key}`} class="section-title">{group.label}</h2>
            <span class="count">{group.rows.length}</span>
          </div>
          <div class="list-stack panel list">
            {#each paged.items as row (row.id)}
              <TransactionRow
                {row}
                accountName={null}
                showCategoryPicker
                linkAccount={false}
                onCategoryChange={(categoryId) => void ledger.setCategory(row.id, categoryId)}
                onAnnotationsChange={(note, tags) => void ledger.setAnnotations(row.id, note, tags)}
              />
            {/each}
            <PaginationBar
              page={paged.page}
              pageCount={paged.pageCount}
              from={paged.from}
              to={paged.to}
              total={paged.total}
              label={`Pagination for ${group.label}`}
              onPageChange={(next) => {
                pagesByGroup = { ...pagesByGroup, [group.key]: next };
              }}
            />
          </div>
        </section>
      {/each}
    </div>
  {/if}
</section>

<style>
  .groups {
    display: grid;
    gap: calc(var(--space) * 2.5);
  }

  .group-head {
    display: flex;
    gap: var(--space);
    align-items: baseline;
    margin-bottom: calc(var(--space) * 1);
  }

  .group-head .section-title {
    margin: 0;
  }

  .count {
    min-width: 1.4rem;
    padding: 0.1rem 0.4rem;
    border-radius: 999px;
    background: var(--brand-surface-variant);
    color: var(--brand-on-surface);
    font-size: 0.75rem;
    font-weight: 500;
    text-align: center;
  }

  .list {
    padding: calc(var(--space) * 0.5) calc(var(--space) * 2);
  }
</style>
