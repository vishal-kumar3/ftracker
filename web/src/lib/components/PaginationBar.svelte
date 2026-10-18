<script lang="ts">
  type Props = {
    page: number;
    pageCount: number;
    from: number;
    to: number;
    total: number;
    onPageChange: (page: number) => void;
    label?: string;
  };

  let {
    page,
    pageCount,
    from,
    to,
    total,
    onPageChange,
    label = "Pagination",
  }: Props = $props();
</script>

{#if total > 0 && pageCount > 1}
  <nav class="pager" aria-label={label}>
    <p class="summary" aria-live="polite">
      Showing {from}–{to} of {total}
    </p>
    <div class="controls">
      <button
        type="button"
        class="btn btn-secondary"
        disabled={page <= 1}
        onclick={() => onPageChange(page - 1)}
      >
        Previous
      </button>
      <span class="page tabular">Page {page} / {pageCount}</span>
      <button
        type="button"
        class="btn btn-secondary"
        disabled={page >= pageCount}
        onclick={() => onPageChange(page + 1)}
      >
        Next
      </button>
    </div>
  </nav>
{/if}

<style>
  .pager {
    display: flex;
    flex-wrap: wrap;
    gap: calc(var(--space) * 1.5);
    align-items: center;
    justify-content: space-between;
    margin-top: calc(var(--space) * 1.5);
    padding-top: calc(var(--space) * 1.5);
    border-top: 1px solid var(--c-border-subtle);
  }

  .summary,
  .page {
    margin: 0;
    color: var(--c-text-secondary);
    font-size: 0.85rem;
  }

  .controls {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space);
    align-items: center;
  }

  .controls .btn {
    min-height: 36px;
    padding: calc(var(--space) * 0.5) calc(var(--space) * 1.25);
    font-size: 0.85rem;
  }
</style>
