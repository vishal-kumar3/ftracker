<script lang="ts">
  import {
    buildDueTimeline,
    type DueTimelineGroup,
    type DueTimelineItem,
  } from "../analytics/dueTimeline";
  import { formatInrMajor, formatOccurredAt } from "../format/money";
  import { hrefFor } from "../router";
  import { ledger } from "../store/ledger.svelte";

  type Props = {
    accountId?: string | null;
  };

  let { accountId = null }: Props = $props();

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
      <section class="group" data-group={group.id}>
        <h3>{group.label}</h3>
        <ul>
          {#each group.items as item (item.statement.id)}
            <li>
              <div class="row">
                <div>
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
                  <p class="meta">
                    Total due {formatInrMajor(item.statement.totalDueMinor)}
                    {#if item.statement.minimumDueMinor !== null}
                      · Min {formatInrMajor(item.statement.minimumDueMinor)}
                    {/if}
                    · Due {formatOccurredAt(item.statement.dueDateEpochMs)}
                    · {statusLabel(item.statement.status)}
                    {#if item.statement.paidMinor > 0}
                      · Paid {formatInrMajor(item.statement.paidMinor)}
                    {/if}
                  </p>
                </div>
                <div class="actions">
                  {#if item.group !== "paid"}
                    <button
                      type="button"
                      class="link"
                      onclick={() => void ledger.markStatementPaid(item.statement.id)}
                    >
                      Mark paid
                    </button>
                  {:else}
                    <button
                      type="button"
                      class="link"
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
      </section>
    {/each}
  </div>
{/if}

<style>
  .empty {
    margin: 0;
    color: var(--brand-on-surface-variant);
  }

  .timeline {
    display: grid;
    gap: calc(var(--space) * 3);
  }

  .group h3 {
    margin: 0 0 calc(var(--space) * 1.5);
    font-size: 0.95rem;
  }

  .group[data-group="overdue"] h3 {
    color: var(--error, #b3261e);
  }

  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }

  li {
    padding: calc(var(--space) * 1.5) 0;
    border-bottom: 1px solid var(--border);
  }

  .row {
    display: flex;
    justify-content: space-between;
    gap: calc(var(--space) * 2);
    align-items: flex-start;
  }

  .card {
    color: inherit;
    font-weight: 600;
    text-decoration: none;
  }

  a.card:hover {
    color: var(--brand-primary);
  }

  .meta {
    margin: calc(var(--space) * 0.5) 0 0;
    color: var(--brand-on-surface-variant);
    font-size: 0.85rem;
  }

  .actions {
    flex-shrink: 0;
  }

  .link {
    padding: 0;
    border: none;
    background: none;
    color: var(--brand-primary);
    font: inherit;
    cursor: pointer;
  }
</style>
