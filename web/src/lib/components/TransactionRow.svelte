<script lang="ts">
  import type { SyncTransaction } from "../api/types";
  import { labelCategory } from "../categories";
  import { formatOccurredCompact } from "../format/money";
  import { hrefFor } from "../router";
  import Amount from "./Amount.svelte";
  import CategoryPicker from "./CategoryPicker.svelte";

  type Props = {
    row: SyncTransaction;
    accountName?: string | null;
    showCategoryPicker?: boolean;
    linkAccount?: boolean;
    onCategoryChange?: (categoryId: string | null) => void;
    onDelete?: () => void;
  };

  let {
    row,
    accountName = null,
    showCategoryPicker = false,
    linkAccount = true,
    onCategoryChange,
    onDelete,
  }: Props = $props();

  const accountHref: string | null = $derived(
    linkAccount && row.accountId !== null
      ? hrefFor({ name: "card", accountId: row.accountId })
      : null
  );

  const metaParts: string[] = $derived.by(() => {
    const parts: string[] = [];
    if (row.instrumentLastDigits) {
      parts.push(`••••${row.instrumentLastDigits}`);
    }
    parts.push(row.channel);
    if (row.type === "TRANSFER") {
      parts.push("transfer");
    }
    if (row.reference) {
      parts.push(row.reference);
    }
    parts.push(formatOccurredCompact(row.occurredAtEpochMs));
    return parts;
  });

  const rawText: string | null = $derived(
    row.descriptionRaw?.trim() ? row.descriptionRaw.trim() : null
  );
</script>

<article class="row">
  <div class="main">
    <div class="title">
      <strong>{row.merchantName ?? "Unknown merchant"}</strong>
      {#if !showCategoryPicker}
        <span class="category">{labelCategory(row.categoryId)}</span>
      {/if}
    </div>
    <div class="meta">
      {#if accountHref && accountName}
        <a href={accountHref}>{accountName}</a>
        {#if metaParts.length > 0}
          <span> · {metaParts.join(" · ")}</span>
        {/if}
      {:else if accountName}
        <span>{accountName}</span>
        {#if metaParts.length > 0}
          <span> · {metaParts.join(" · ")}</span>
        {/if}
      {:else if row.sourceBankCode}
        <span>{[row.sourceBankCode, ...metaParts].join(" · ")}</span>
      {:else}
        <span>{metaParts.join(" · ")}</span>
      {/if}
    </div>
    {#if rawText !== null}
      <details class="raw">
        <summary>Raw notification / statement</summary>
        <pre>{rawText}</pre>
      </details>
    {/if}
  </div>
  <div class="actions">
    <Amount amountMinor={row.amountMinor} type={row.type} emphasize />
    {#if showCategoryPicker && onCategoryChange}
      <CategoryPicker value={row.categoryId} onChange={onCategoryChange} />
    {/if}
    {#if onDelete}
      <button type="button" class="btn btn-danger delete" onclick={onDelete}>Delete</button>
    {/if}
  </div>
</article>

<style>
  .row {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
    gap: calc(var(--space) * 1.5) calc(var(--space) * 2);
    align-items: center;
    padding: calc(var(--space) * 1.25) 0;
    border-bottom: 1px solid var(--border);
  }

  .row:last-child {
    border-bottom: none;
  }

  .main {
    min-width: 0;
  }

  .title {
    display: flex;
    flex-wrap: wrap;
    gap: calc(var(--space) * 0.75);
    align-items: baseline;
  }

  .title strong {
    font-weight: 600;
    overflow-wrap: anywhere;
  }

  .category {
    color: var(--brand-on-surface-variant);
    font-size: 0.85rem;
  }

  .meta {
    margin-top: calc(var(--space) * 0.25);
    color: var(--brand-on-surface-variant);
    font-size: 0.8rem;
    overflow-wrap: anywhere;
  }

  .meta a {
    color: var(--brand-primary);
    text-decoration: none;
  }

  .meta a:hover {
    text-decoration: underline;
  }

  .raw {
    margin-top: calc(var(--space) * 0.75);
  }

  .raw summary {
    cursor: pointer;
    color: var(--brand-on-surface-variant);
    font-size: 0.8rem;
  }

  .raw pre {
    margin: calc(var(--space) * 0.75) 0 0;
    padding: calc(var(--space) * 1);
    border: 1px solid var(--border);
    border-radius: 4px;
    background: var(--brand-surface);
    color: var(--brand-on-surface-variant);
    font-family: var(--font-mono);
    font-size: 0.75rem;
    white-space: pre-wrap;
    overflow-wrap: anywhere;
  }

  .actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space);
    align-items: center;
    justify-content: flex-end;
  }

  .delete {
    min-height: 32px;
    padding: calc(var(--space) * 0.35) calc(var(--space) * 1);
    font-size: 0.8rem;
  }

  @media (max-width: 720px) {
    .row {
      grid-template-columns: 1fr;
      align-items: stretch;
    }

    .actions {
      flex-direction: row;
      flex-wrap: wrap;
      justify-content: flex-start;
      align-items: center;
    }
  }
</style>
