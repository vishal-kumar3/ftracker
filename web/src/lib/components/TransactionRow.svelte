<script lang="ts">
  import type { SyncTransaction } from "../api/types";
  import { catalogOptions, labelCategory } from "../categories";
  import { formatOccurredCompact } from "../format/money";
  import { hrefFor } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import { formatTagsInput, parseTagsInput } from "../transactions/tags";
  import Amount from "./Amount.svelte";
  import CategoryPicker from "./CategoryPicker.svelte";

  type Props = {
    row: SyncTransaction;
    accountName?: string | null;
    showCategoryPicker?: boolean;
    linkAccount?: boolean;
    onCategoryChange?: (categoryId: string | null) => void;
    onAnnotationsChange?: (note: string | null, tags: string[]) => void;
    onDelete?: () => void;
  };

  let {
    row,
    accountName = null,
    showCategoryPicker = false,
    linkAccount = true,
    onCategoryChange,
    onAnnotationsChange,
    onDelete,
  }: Props = $props();

  let noteDraft = $state("");
  let tagsDraft = $state("");

  $effect(() => {
    noteDraft = row.note ?? "";
    tagsDraft = formatTagsInput(row.tags ?? []);
  });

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

  const tagChips: string[] = $derived(row.tags ?? []);

  function saveAnnotations(): void {
    if (!onAnnotationsChange) {
      return;
    }
    const note: string | null = noteDraft.trim() ? noteDraft.trim() : null;
    onAnnotationsChange(note, parseTagsInput(tagsDraft));
  }
</script>

<article class="row">
  <div class="main">
    <div class="title">
      <strong>{row.merchantName ?? "Unknown merchant"}</strong>
      {#if !showCategoryPicker}
        <span class="category">{labelCategory(row.categoryId, catalogOptions(ledger.categories))}</span>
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
    {#if tagChips.length > 0 && !onAnnotationsChange}
      <div class="tags" aria-label="Tags">
        {#each tagChips as tag}
          <span class="tag">{tag}</span>
        {/each}
      </div>
    {/if}
    {#if row.note && !onAnnotationsChange}
      <p class="note">{row.note}</p>
    {/if}
    {#if onAnnotationsChange}
      <details class="annotate" open={Boolean(row.note || (row.tags ?? []).length)}>
        <summary>Note &amp; tags</summary>
        <div class="annotate-fields">
          <label class="field">
            Note
            <input
              type="text"
              bind:value={noteDraft}
              maxlength="500"
              placeholder="Optional note"
              onblur={saveAnnotations}
            />
          </label>
          <label class="field">
            Tags
            <input
              type="text"
              bind:value={tagsDraft}
              placeholder="work, reimburse"
              onblur={saveAnnotations}
            />
          </label>
        </div>
      </details>
    {/if}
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
      <CategoryPicker
        value={row.categoryId}
        options={catalogOptions(ledger.categories)}
        onChange={onCategoryChange}
      />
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

  .tags {
    display: flex;
    flex-wrap: wrap;
    gap: calc(var(--space) * 0.5);
    margin-top: calc(var(--space) * 0.5);
  }

  .tag {
    font-size: 0.75rem;
    color: var(--brand-on-surface-variant);
    border: 1px solid var(--border);
    padding: 0.1rem 0.4rem;
  }

  .note {
    margin: calc(var(--space) * 0.5) 0 0;
    font-size: 0.85rem;
    color: var(--brand-on-surface);
  }

  .annotate {
    margin-top: calc(var(--space) * 0.75);
  }

  .annotate summary {
    cursor: pointer;
    color: var(--brand-on-surface-variant);
    font-size: 0.8rem;
  }

  .annotate-fields {
    display: grid;
    gap: calc(var(--space) * 0.75);
    margin-top: calc(var(--space) * 0.75);
  }

  .annotate-fields .field {
    display: grid;
    gap: calc(var(--space) * 0.35);
    font-size: 0.8rem;
    color: var(--brand-on-surface-variant);
  }

  .annotate-fields input {
    min-height: 2rem;
    padding: 0.35rem 0.5rem;
    border: 1px solid var(--border);
    border-radius: 4px;
    background: var(--brand-surface);
    color: var(--brand-on-surface);
    font: inherit;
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
