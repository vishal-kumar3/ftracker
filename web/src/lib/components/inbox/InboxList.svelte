<script lang="ts">
  import type { InboxItem } from "../../api/parity/inbox";
  import { catalogOptions } from "../../categories";
  import { formatOccurredAt } from "../../format/money";
  import { inbox } from "../../inbox/inbox.svelte";
  import { bulkPlan, isReady } from "../../inbox/inboxLogic";
  import { ledger } from "../../store/ledger.svelte";
  import AmountText from "../ds/AmountText.svelte";
  import Button from "../ds/Button.svelte";
  import EmptyPanel from "../ds/EmptyPanel.svelte";

  const options = $derived(catalogOptions(ledger.categories));
  const selectedCount: number = $derived(inbox.selectedItems.length);
  const approvableCount: number = $derived(bulkPlan(inbox.selectedItems).approvable.length);
  const selectable: InboxItem[] = $derived(inbox.visible.filter((item) => !item.isPossibleDuplicate));

  function moneyWord(item: InboxItem): string {
    return item.type === "CREDIT" ? "Money in" : item.type === "TRANSFER" ? "Own transfer" : "Money out";
  }

  function suggestedLabel(item: InboxItem): string {
    const id: string | null = item.categoryId ?? item.suggestedCategoryId;
    return options.find((option) => option.id === id)?.label ?? "no category";
  }
</script>

<section class="list" aria-label="Inbox list">
  {#if inbox.visible.length === 0}
    <EmptyPanel kind="noResults" title="Nothing matches these filters" body="Change the filter or the date window to see more spends." />
  {:else}
    <ul class="rows">
      {#each inbox.visible as item (item.transactionId)}
        <li class="row" class:is-selected={inbox.selected.has(item.transactionId)}>
          <label class="pick">
            <input
              type="checkbox"
              checked={inbox.selected.has(item.transactionId)}
              disabled={item.isPossibleDuplicate}
              onchange={() => inbox.toggleSelected(item)}
              aria-label={`Select ${item.merchantName ?? "this spend"}`}
            />
          </label>
          <div class="text">
            <p class="name text-body-m">{item.merchantName ?? "Payee not read"}</p>
            <p class="meta text-body-s">
              {moneyWord(item)} · {item.accountDisplayName ?? "No card matched"} · {formatOccurredAt(item.occurredAtEpochMs)}
            </p>
            <p class="flag text-label-s">
              {#if item.isPossibleDuplicate}
                Possible duplicate. Not selectable: review it on its own.
              {:else if isReady(item)}
                Ready
              {:else}
                Not sure: check before you approve
              {/if}
            </p>
          </div>
          <div class="amount">
            {#if item.amountMinor !== null}
              <AmountText amountMinor={item.amountMinor} tone={item.type === "CREDIT" ? "credit" : "debit"} size="s" />
            {/if}
          </div>
          <div class="row-actions">
            <Button variant="ghost" size="m" onclick={() => void inbox.discard([item])}>Discard</Button>
            <Button variant="ghost" size="m" onclick={() => inbox.open({ kind: "edit", item })}>Edit</Button>
            <Button
              variant="secondary"
              size="m"
              onclick={() => void inbox.approve(item, null, suggestedLabel(item))}
            >
              Approve
            </Button>
          </div>
        </li>
      {/each}
    </ul>
  {/if}
</section>

{#if selectedCount > 0}
  <div class="bulk" role="region" aria-label="Bulk actions">
    <p class="text-label-l">
      {selectedCount} selected{approvableCount < selectedCount ? ` · ${selectedCount - approvableCount} will be skipped` : ""}
    </p>
    <Button variant="primary" size="m" disabled={approvableCount === 0} onclick={() => void inbox.approveSelected()}>
      Approve selected
    </Button>
    <Button
      variant="danger"
      size="m"
      onclick={() => inbox.open({ kind: "discard", items: inbox.selectedItems })}
    >
      Discard selected
    </Button>
    <Button variant="ghost" size="m" onclick={() => inbox.selectAllVisible()} disabled={selectable.length === 0}>
      Select all
    </Button>
    <Button variant="ghost" size="m" onclick={() => inbox.clearSelection()}>Clear</Button>
  </div>
{/if}

<style>
  .rows {
    display: grid;
    margin: 0;
    padding: 0;
    list-style: none;
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--comp-radius-card);
    background: var(--v3-surface-1);
    overflow: hidden;
  }

  .row {
    display: grid;
    grid-template-columns: auto minmax(0, 1fr) auto auto;
    gap: var(--space-12);
    align-items: center;
    padding: var(--space-12) var(--space-16);
    border-top: 1px solid var(--v3-line-soft);
    color: var(--v3-text-1);
  }

  .row:first-child {
    border-top: 0;
  }

  .row.is-selected {
    background: var(--v3-surface-2);
  }

  .pick {
    display: grid;
    place-items: center;
    min-width: var(--size-touch-min);
    min-height: var(--size-touch-min);
  }

  .pick input {
    width: 1.1rem;
    height: 1.1rem;
    accent-color: var(--c-accent-default);
  }

  .text p {
    margin: 0;
  }

  .meta,
  .flag {
    color: var(--v3-text-2);
  }

  .row-actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-4);
    justify-content: flex-end;
  }

  .bulk {
    position: fixed;
    left: 50%;
    bottom: calc(var(--space-16) + env(safe-area-inset-bottom, 0px));
    z-index: 40;
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-8);
    align-items: center;
    justify-content: center;
    width: min(calc(100% - var(--space-32)), 48rem);
    padding: var(--space-12) var(--space-16);
    transform: translateX(-50%);
    border-radius: var(--comp-radius-card);
    background: var(--c-surface-inverse);
    color: var(--c-text-inverse);
    box-shadow: var(--elevation-3);
  }

  .bulk p {
    margin: 0 var(--space-8) 0 0;
  }

  @media (max-width: 600px) {
    .row {
      grid-template-columns: auto minmax(0, 1fr);
    }

    .amount {
      grid-column: 2;
    }

    .row-actions {
      grid-column: 1 / -1;
      justify-content: flex-start;
    }
  }
</style>
