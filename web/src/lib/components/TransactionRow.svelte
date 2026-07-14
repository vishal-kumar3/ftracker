<script lang="ts">
  import type { SyncTransaction } from "../api/types";
  import { labelCategory } from "../categories";
  import { formatOccurredAt } from "../format/money";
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
    parts.push(formatOccurredAt(row.occurredAtEpochMs));
    return parts;
  });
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
  </div>
  <div class="actions">
    <Amount amountMinor={row.amountMinor} type={row.type} />
    {#if showCategoryPicker && onCategoryChange}
      <CategoryPicker value={row.categoryId} onChange={onCategoryChange} />
    {/if}
    {#if onDelete}
      <button type="button" class="delete" onclick={onDelete}>Delete</button>
    {/if}
  </div>
</article>

<style>
  .row {
    display: flex;
    gap: calc(var(--space) * 2);
    justify-content: space-between;
    align-items: flex-start;
    padding: calc(var(--space) * 1.5) 0;
    border-bottom: 1px solid var(--border);
  }

  .main {
    min-width: 0;
    flex: 1;
  }

  .title {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space);
    align-items: baseline;
  }

  .category {
    color: var(--brand-on-surface-variant);
    font-size: 0.9rem;
  }

  .meta {
    margin-top: calc(var(--space) * 0.5);
    color: var(--brand-on-surface-variant);
    font-size: 0.85rem;
  }

  .meta a {
    color: var(--brand-primary);
    text-decoration: none;
  }

  .meta a:hover {
    text-decoration: underline;
  }

  .actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space);
    align-items: center;
    justify-content: flex-end;
  }

  .delete {
    padding: calc(var(--space) * 0.75) var(--space);
    border: 1px solid var(--border);
    border-radius: 4px;
    background: transparent;
    color: var(--danger);
  }

  .delete:hover {
    background: color-mix(in srgb, var(--danger) 10%, transparent);
  }

  @media (max-width: 720px) {
    .row {
      flex-direction: column;
    }

    .actions {
      width: 100%;
      justify-content: space-between;
    }
  }
</style>
