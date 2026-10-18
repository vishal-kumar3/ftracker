<script lang="ts">
  import {
    buildDueTimeline,
    type DueTimelineGroup,
    type DueTimelineItem,
  } from "../analytics/dueTimeline";
  import { formatDateOnly, formatInrMajor } from "../format/money";
  import { hrefFor } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import { paginate } from "../ui/paginate";
  import PaginationBar from "./PaginationBar.svelte";

  type Props = {
    accountId?: string | null;
  };

  let { accountId = null }: Props = $props();

  const PAGE_SIZE = 10;
  let pagesByGroup: Record<string, number> = $state({});

  const groups = $derived.by((): DueTimelineGroup[] => {
    const statements =
      accountId === null
        ? ledger.activeStatements
        : ledger.activeStatements.filter((row) => row.accountId === accountId);
    return buildDueTimeline(statements, ledger.activeAccounts);
  });

  function cardLabel(item: DueTimelineItem): string {
    if (item.account !== null) {
      return item.account.displayName;
    }
    return "Unknown card";
  }

  function statusLabel(status: string): string {
    return status.replaceAll("_", " ").toLowerCase();
  }
</script>

{#if groups.length === 0}
  <p class="empty">No statement alerts yet. Bank statement notifications create dues here.</p>
{:else}
  <div class="timeline" role="region" aria-label="Statement due timeline">
    {#each groups as group (group.id)}
      {@const paged = paginate(group.items, pagesByGroup[group.id] ?? 1, PAGE_SIZE)}
      <section class="group panel" data-group={group.id}>
        <h3>{group.label}</h3>
        <ul>
          {#each paged.items as item (item.statement.id)}
            <li>
              <div class="row">
                <div class="copy">
                  {#if accountId === null}
                    <a
                      class="card"
                      href={hrefFor({ name: "card", accountId: item.statement.accountId })}
                    >
                      {cardLabel(item)}
                    </a>
                  {:else}
                    <strong class="card">{cardLabel(item)}</strong>
                  {/if}
                  <p class="amount tabular">{formatInrMajor(item.outstandingMinor)}</p>
                  <p class="meta">
                    Due {formatDateOnly(item.statement.dueDateEpochMs)}
                    · {statusLabel(item.statement.status)}
                    {#if item.statement.minimumDueMinor !== null}
                      · Min {formatInrMajor(item.statement.minimumDueMinor)}
                    {/if}
                    {#if item.statement.paidMinor > 0}
                      · Paid {formatInrMajor(item.statement.paidMinor)}
                    {/if}
                    · Total {formatInrMajor(item.statement.totalDueMinor)}
                  </p>
                </div>
                <div class="actions">
                  {#if item.group !== "paid"}
                    <button
                      type="button"
                      class="btn btn-secondary"
                      onclick={() => void ledger.markStatementPaid(item.statement.id)}
                    >
                      Mark paid
                    </button>
                  {:else}
                    <button
                      type="button"
                      class="btn btn-ghost"
                      onclick={() => void ledger.reopenStatement(item.statement.id)}
                    >
                      Undo paid
                    </button>
                  {/if}
                </div>
              </div>
            </li>
          {/each}
        </ul>
        <PaginationBar
          page={paged.page}
          pageCount={paged.pageCount}
          from={paged.from}
          to={paged.to}
          total={paged.total}
          label={`Pagination for ${group.label}`}
          onPageChange={(next) => {
            pagesByGroup = { ...pagesByGroup, [group.id]: next };
          }}
        />
      </section>
    {/each}
  </div>
{/if}

<style>
  .empty {
    margin: 0;
    color: var(--c-text-secondary);
  }

  .timeline {
    display: grid;
    gap: calc(var(--space) * 1.5);
  }

  .group h3 {
    margin: 0 0 calc(var(--space) * 1.25);
    font-size: 0.9rem;
    font-weight: 600;
  }

  .group[data-group="overdue"] h3 {
    color: var(--c-status-overdue);
  }

  .group[data-group="due_soon"] h3 {
    color: var(--c-status-warning);
  }

  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }

  li {
    padding: calc(var(--space) * 1.25) 0;
    border-bottom: 1px solid var(--c-border-subtle);
  }

  li:first-child {
    padding-top: 0;
  }

  li:last-child {
    padding-bottom: 0;
    border-bottom: none;
  }

  .row {
    display: flex;
    flex-wrap: wrap;
    justify-content: space-between;
    gap: calc(var(--space) * 1.5);
    align-items: flex-start;
  }

  .copy {
    min-width: 0;
    flex: 1 1 12rem;
  }

  .card {
    color: inherit;
    font-weight: 600;
    text-decoration: none;
  }

  a.card:hover {
    color: var(--c-accent-default);
  }

  .amount {
    margin: calc(var(--space) * 0.5) 0 0;
    font-size: 1.15rem;
    font-weight: 600;
    letter-spacing: -0.02em;
  }

  .meta {
    margin: calc(var(--space) * 0.5) 0 0;
    color: var(--c-text-secondary);
    font-size: 0.85rem;
    overflow-wrap: anywhere;
  }

  .actions {
    flex-shrink: 0;
  }

  .actions .btn {
    min-height: 36px;
    padding: calc(var(--space) * 0.5) calc(var(--space) * 1.25);
    font-size: 0.85rem;
  }
</style>
