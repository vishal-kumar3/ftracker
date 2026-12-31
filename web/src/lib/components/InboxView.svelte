<script lang="ts">
  import { onMount } from "svelte";
  import { formatOccurredAt } from "../format/money";
  import { inbox } from "../inbox/inbox.svelte";
  import { countByFilter, type InboxFilter } from "../inbox/inboxLogic";
  import Button from "./ds/Button.svelte";
  import EmptyPanel from "./ds/EmptyPanel.svelte";
  import Segmented from "./ds/Segmented.svelte";
  import Skeleton from "./ds/Skeleton.svelte";
  import InboxCard from "./inbox/InboxCard.svelte";
  import InboxList from "./inbox/InboxList.svelte";
  import InboxPrompts from "./inbox/InboxPrompts.svelte";
  import UnreadableList from "./inbox/UnreadableList.svelte";
  import PageHeader from "./PageHeader.svelte";
  import { shortcutBlocked } from "./spends/keyboard";

  const counts = $derived(countByFilter(inbox.items, inbox.unreadableCount));
  const filterOptions = $derived<{ value: InboxFilter; label: string; count: number }[]>([
    { value: "all", label: "All", count: counts.all },
    { value: "ready", label: "Ready", count: counts.ready },
    { value: "unsure", label: "Not sure", count: counts.unsure },
    { value: "teach", label: "Needs teaching", count: counts.teach },
  ]);
  const description: string = $derived(
    `${inbox.count} to check · ${inbox.unreadableCount} to teach · ${formatOccurredAt(Date.now())}`,
  );
  const position: string = $derived(
    inbox.visible.length === 0
      ? ""
      : `${inbox.index + 1} of ${inbox.visible.length} · ${inbox.visible.length - inbox.index - 1} left`,
  );
  const filtersActive: boolean = $derived(inbox.accountId !== "" || inbox.dateWindow !== "all");
  const emptyInbox: boolean = $derived(inbox.loaded && inbox.count === 0 && inbox.unreadableCount === 0);

  onMount(() => {
    void inbox.load();
  });

  function onKey(event: KeyboardEvent): void {
    if (event.key !== "?" || shortcutBlocked(event)) return;
    inbox.open({ kind: "keys" });
  }

  function clearFilters(): void {
    inbox.accountId = "";
    inbox.dateWindow = "all";
    inbox.setFilter("all");
  }
</script>

<svelte:window onkeydown={onKey} />

<section class="inbox">
  <PageHeader title="Inbox" {description}>
    {#snippet actions()}
      {#if inbox.filter !== "teach"}
        <Segmented
          label="View"
          options={[
            { value: "card", label: "Card" },
            { value: "list", label: "List" },
          ]}
          value={inbox.view}
          onchange={(next) => (inbox.view = next === "list" ? "list" : "card")}
        />
      {/if}
      <Button variant="secondary" size="m" onclick={() => inbox.open({ kind: "filters" })}>
        {filtersActive ? "Filters on" : "Filters"}
      </Button>
      <Button variant="secondary" size="m" onclick={() => inbox.open({ kind: "options" })}>Options</Button>
    {/snippet}
  </PageHeader>

  {#if inbox.loaded && !emptyInbox}
    <div class="status">
      <Segmented label="Show" options={filterOptions} value={inbox.filter} onchange={(next) => inbox.setFilter(next)} />
      {#if inbox.filter !== "teach" && inbox.view === "card" && position !== ""}
        <p class="text-label-m position">{position}</p>
      {/if}
    </div>
  {/if}

  {#if inbox.error && !inbox.loaded}
    <div class="banner" role="alert">
      <p class="text-body-m">Couldn't load the Inbox from your phone. {inbox.error}. Nothing is lost.</p>
      <Button variant="secondary" size="m" onclick={() => void inbox.load()}>Try again</Button>
    </div>
  {:else if !inbox.loaded}
    <div class="loading" aria-busy="true" aria-label="Loading the Inbox">
      <Skeleton height="6rem" radius="var(--comp-radius-card)" />
      <Skeleton height="3rem" />
    </div>
  {:else if emptyInbox}
    <EmptyPanel
      kind="inboxZero"
      title="Inbox zero."
      body="Nothing is waiting for review. Bank alerts are read on your phone, and new ones show up here after you refresh."
    />
  {:else if inbox.filter === "teach"}
    <UnreadableList />
  {:else if inbox.view === "card"}
    {#if inbox.current}
      <InboxCard item={inbox.current} />
    {:else}
      <EmptyPanel
        kind="noResults"
        title="Nothing matches these filters"
        body="Show every spend again to see what is waiting."
        actionLabel="Show everything"
        onaction={clearFilters}
      />
    {/if}
  {:else}
    <InboxList />
  {/if}

  {#if inbox.view === "card" && inbox.filter !== "teach" && inbox.loaded && !emptyInbox}
    <ul class="keys text-label-s" aria-label="Keyboard shortcuts">
      <li><kbd>A</kbd> Approve</li>
      <li><kbd>D</kbd> Discard</li>
      <li><kbd>E</kbd> Edit</li>
      <li><kbd>B</kbd> Bank message</li>
      <li><kbd>1</kbd>–<kbd>3</kbd> Pick category</li>
      <li><kbd>M</kbd> More categories</li>
      <li><kbd>J</kbd> <kbd>K</kbd> Next</li>
      <li><kbd>Z</kbd> Undo</li>
      <li><kbd>?</kbd> Help</li>
    </ul>
  {/if}
</section>

<InboxPrompts />

<style>
  .inbox {
    display: grid;
    gap: var(--space-20);
    color: var(--v3-text-1);
  }

  .status {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-12);
    align-items: center;
    justify-content: space-between;
  }

  .position {
    margin: 0;
    color: var(--v3-text-2);
  }

  .banner {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-12);
    align-items: center;
    justify-content: space-between;
    padding: var(--space-16);
    border-radius: var(--comp-radius-card);
    background: var(--c-status-warning-subtle);
    color: var(--v3-text-1);
  }

  .banner p {
    margin: 0;
  }

  .loading {
    display: grid;
    gap: var(--space-12);
  }

  .keys {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-8) var(--space-16);
    margin: 0;
    padding: 0;
    list-style: none;
    color: var(--v3-text-2);
  }

  .keys li {
    display: inline-flex;
    gap: var(--space-4);
    align-items: center;
  }

  kbd {
    min-width: 1.4rem;
    padding: 0 var(--space-4);
    border: 1px solid var(--v3-line-control);
    border-radius: var(--radius-xs);
    font: inherit;
    text-align: center;
  }

  @media (max-width: 600px) {
    .keys {
      display: none;
    }
  }
</style>
