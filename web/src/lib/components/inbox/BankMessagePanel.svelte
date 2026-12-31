<script lang="ts">
  import type { InboxItem } from "../../api/parity/inbox";
  import { catalogOptions } from "../../categories";
  import { formatOccurredAt } from "../../format/money";
  import { highlightSegments, messageHighlightTerms } from "../../inbox/inboxLogic";
  import { inbox } from "../../inbox/inbox.svelte";
  import { ledger } from "../../store/ledger.svelte";
  import Button from "../ds/Button.svelte";
  import SidePanel from "../ds/SidePanel.svelte";

  type Props = { item: InboxItem };

  let { item }: Props = $props();

  const segments = $derived(highlightSegments(item.text, messageHighlightTerms(item)));
  const suggestedId: string | null = $derived(item.categoryId ?? item.suggestedCategoryId);
  const suggestedLabel: string | null = $derived(
    catalogOptions(ledger.categories).find((option) => option.id === suggestedId)?.label ?? null,
  );
  const approveLabel: string = $derived(suggestedLabel === null ? "Approve" : `Approve as ${suggestedLabel}`);
</script>

<SidePanel open title="Bank message" onclose={() => inbox.close()}>
  <div class="message">
    <p class="text-label-m source">
      {item.accountDisplayName ?? "No card matched"} · {formatOccurredAt(item.postedAtEpochMs)}
    </p>
    <p class="text-body-m body">
      {#each segments as segment, position (position)}
        {#if segment.hit}<mark>{segment.text}</mark>{:else}{segment.text}{/if}
      {/each}
    </p>
    <p class="text-body-s">Marked: amount, card digits and payee, as the alert wrote them.</p>
  </div>

  {#snippet footer()}
    <Button variant="secondary" size="m" onclick={() => inbox.open({ kind: "edit", item })}>Something here is wrong</Button>
    <Button variant="secondary" size="m" onclick={() => { inbox.close(); void inbox.discard([item]); }}>Discard</Button>
    <Button variant="primary" size="m" onclick={() => { inbox.close(); void inbox.approve(item, suggestedId, suggestedLabel ?? "no category"); }}>
      {approveLabel}
    </Button>
  {/snippet}
</SidePanel>

<style>
  .message {
    display: grid;
    gap: var(--space-16);
  }

  .source,
  .message p {
    margin: 0;
  }

  .source {
    color: var(--v3-text-2);
  }

  .body {
    padding: var(--space-16);
    border-radius: var(--comp-radius-card);
    background: var(--v3-surface-2);
    overflow-wrap: anywhere;
    white-space: pre-wrap;
  }

  mark {
    padding: 0 var(--space-2);
    border-radius: var(--radius-xs);
    background: var(--c-accent-subtle);
    color: inherit;
    font-weight: 600;
    text-decoration: underline;
  }
</style>
