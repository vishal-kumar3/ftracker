<script lang="ts">
  import { markBillPaid } from "../accounts/accountActions";
  import { cardLookOf } from "../accounts/cardLook";
  import {
    buildCardStack,
    combinedRewardsThisMonth,
    compareCardAttention,
    formatRatePct,
    totalOutstandingMinor,
    type CardStackRow,
  } from "../analytics/cardMetrics";
  import { buildDueTimeline, type DueTimelineItem } from "../analytics/dueTimeline";
  import { outstandingMinor, statusLabel } from "../analytics/paymentMath";
  import { formatDateOnly, formatInrWhole } from "../format/money";
  import { navigate, hrefFor } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import type { SyncAccount, SyncStatement } from "../api/types";
  import AccountFormPanel from "./accounts/AccountFormPanel.svelte";
  import CardArt from "./accounts/CardArt.svelte";
  import Button from "./ds/Button.svelte";
  import Dialog from "./ds/Dialog.svelte";
  import EmptyState from "./ds/EmptyState.svelte";
  import PageHeader from "./ds/PageHeader.svelte";
  import Pill from "./ds/Pill.svelte";
  import type { StatusTone } from "./ds/logic";

  const rows: CardStackRow[] = $derived(
    buildCardStack(ledger.approvedAccounts, ledger.activeStatements, ledger.activeRows).sort(compareCardAttention),
  );
  const needsApproval: SyncAccount[] = $derived(ledger.needsApprovalAccounts);
  const archived: SyncAccount[] = $derived(
    ledger.activeAccounts.filter((account) => account.isArchived).sort((a, b) => a.displayName.localeCompare(b.displayName)),
  );
  const outstanding: number = $derived(totalOutstandingMinor(rows));
  const combinedRewards = $derived(
    combinedRewardsThisMonth(ledger.activeAccounts, ledger.activeRewardEntries, ledger.activeRows, Date.now()),
  );
  const dueRows: CardStackRow[] = $derived(rows.filter((row) => row.outstandingMinor !== null && row.outstandingMinor > 0));
  const upcoming: DueTimelineItem[] = $derived(
    buildDueTimeline(ledger.activeStatements, ledger.activeAccounts)
      .filter((group) => group.id !== "paid")
      .flatMap((group) => group.items)
      .slice(0, 8),
  );

  let adding = $state(false);
  let approving = $state<SyncAccount | null>(null);
  let editing = $state<SyncAccount | null>(null);
  let rejecting = $state<SyncAccount | null>(null);
  let isRejecting = $state(false);

  function billTone(statement: SyncStatement | null): { label: string; tone: StatusTone } {
    if (statement === null) return { label: "No bill due", tone: "neutral" };
    if (statement.status === "OVERDUE") return { label: "Overdue", tone: "overdue" };
    if (statement.paidMinor > 0) return { label: "Part paid", tone: "accent" };
    return { label: "Nothing paid yet", tone: "warning" };
  }

  function openBillFor(row: CardStackRow): SyncStatement | null {
    const open: SyncStatement[] = ledger.activeStatements
      .filter((statement) => statement.accountId === row.account.id && outstandingMinor(statement) > 0)
      .sort((a, b) => a.dueDateEpochMs - b.dueDateEpochMs);
    return open[0] ?? null;
  }

  async function rejectNow(): Promise<void> {
    if (rejecting === null || isRejecting) return;
    isRejecting = true;
    try {
      await ledger.rejectAccount(rejecting.id);
      rejecting = null;
    } finally {
      isRejecting = false;
    }
  }

  const firstDue: CardStackRow | undefined = $derived(dueRows[0]);
  const summary: string = $derived.by(() => {
    if (dueRows.length === 0) return "Nothing due on your cards.";
    const count: string = `${formatInrWhole(outstanding)} due on ${dueRows.length} ${dueRows.length === 1 ? "card" : "cards"}`;
    const first: string =
      firstDue?.nextDueEpochMs != null
        ? `${firstDue.account.displayName} comes first, on ${formatDateOnly(firstDue.nextDueEpochMs)}.`
        : "";
    return `${count}. ${first}`.trim();
  });
</script>

<PageHeader title="Accounts" sub={summary}>
  {#snippet actions()}
    <Button variant="secondary" size="m" onclick={() => navigate({ name: "import" })}>Import statement</Button>
    <Button size="m" onclick={() => (adding = true)}>Add an account</Button>
  {/snippet}
</PageHeader>

{#if needsApproval.length > 0}
  <section class="block" aria-labelledby="approval-title">
    <h2 id="approval-title" class="section-title">Needs approval</h2>
    <p class="helper">New from bank alerts. Approve one before its spends count.</p>
    <ul class="rows">
      {#each needsApproval as account (account.id)}
        <li class="row">
          <div class="copy">
            <span class="name">{account.displayName}</span>
            <span class="helper tabular">{[account.bankCode, account.lastDigits ? `••••${account.lastDigits}` : null].filter(Boolean).join(" · ")}</span>
          </div>
          <div class="row-actions">
            <Button size="m" onclick={() => (approving = account)}>Approve</Button>
            <Button variant="ghost" size="m" onclick={() => (rejecting = account)}>Not mine</Button>
          </div>
        </li>
      {/each}
    </ul>
  </section>
{/if}

{#if rows.length === 0}
  <EmptyState title="No approved accounts yet" body="Add an account here, or approve one that bank alerts found.">
    {#snippet actions()}
      <Button size="m" onclick={() => (adding = true)}>Add an account</Button>
    {/snippet}
  </EmptyState>
{:else}
  <section aria-labelledby="accounts-title" class="block">
    <h2 id="accounts-title" class="section-title">Your accounts</h2>
    {#if combinedRewards.returnRateBps !== null}
      <p class="helper tabular">
        All cards: {formatRatePct(combinedRewards.returnRateBps)}% back this month (estimate)
        {#if combinedRewards.cardsWithoutValue > 0}
          · {combinedRewards.cardsWithoutValue} card{combinedRewards.cardsWithoutValue === 1 ? "" : "s"} with points but no value per point left out.
        {/if}
      </p>
    {/if}
    <ul class="grid">
      {#each rows as row (row.account.id)}
        {@const bill = openBillFor(row)}
        {@const state = billTone(bill)}
        {@const isCard = row.account.kind === "CREDIT_CARD"}
        <li>
          <a class="tile" href={hrefFor({ name: "card", accountId: row.account.id })}>
            <div class="art">
              <CardArt
                look={cardLookOf(row.account.colorHex, row.account.id)}
                name={row.account.displayName}
                digits={row.account.lastDigits}
                bankCode={row.account.bankCode}
                isCard={isCard}
              />
            </div>
            <div class="facts">
              {#if isCard}
                {#if bill !== null}
                  <span class="amount tabular">{formatInrWhole(outstandingMinor(bill))}</span>
                  <span class="line">Due {formatDateOnly(bill.dueDateEpochMs)}</span>
                {:else}
                  <span class="amount">No bill due</span>
                  <span class="line">No open statement</span>
                {/if}
                <Pill tone={state.tone} label={state.label} />
              {:else}
                <span class="amount tabular">{formatInrWhole(row.spendMtdMinor)}</span>
                <span class="line">Spent this month</span>
                <Pill tone="neutral" label="Bank account" />
              {/if}
            </div>
          </a>
        </li>
      {/each}
    </ul>
  </section>
{/if}

{#if archived.length > 0}
  <section class="block" aria-labelledby="archived-title">
    <h2 id="archived-title" class="section-title">Archived</h2>
    <p class="helper">Hidden from the list above. Their spends still count.</p>
    <ul class="rows">
      {#each archived as account (account.id)}
        <li class="row">
          <div class="copy">
            <span class="name">{account.displayName}</span>
            <span class="helper tabular">{[account.bankCode, account.lastDigits ? `••••${account.lastDigits}` : null].filter(Boolean).join(" · ")}</span>
          </div>
          <Button variant="secondary" size="m" onclick={() => (editing = account)}>Restore</Button>
        </li>
      {/each}
    </ul>
  </section>
{/if}

{#if upcoming.length > 0}
  <section class="block" aria-labelledby="upcoming-title">
    <h2 id="upcoming-title" class="section-title">Coming up</h2>
    <p class="helper">Mark a bill paid once you have paid it outside the app. Ftracker does not pay banks.</p>
    <ul class="rows">
      {#each upcoming as item (item.statement.id)}
        <li class="row">
          <a class="copy link" href={hrefFor({ name: "card", accountId: item.statement.accountId })}>
            <span class="name">{item.account?.displayName ?? "Unknown card"}</span>
            <span class="helper tabular">
              Due {formatDateOnly(item.statement.dueDateEpochMs)} · {statusLabel(item.statement.status)}
              {#if item.statement.minimumDueMinor !== null}· Minimum {formatInrWhole(item.statement.minimumDueMinor)}{/if}
            </span>
          </a>
          <div class="row-actions">
            <span class="amount-small tabular">{formatInrWhole(item.outstandingMinor)}</span>
            <Button variant="secondary" size="m" onclick={() => void markBillPaid(item.statement)}>Mark paid</Button>
          </div>
        </li>
      {/each}
    </ul>
  </section>
{/if}

{#if adding}
  <AccountFormPanel mode="add" account={null} onclose={() => (adding = false)} />
{/if}
{#if approving !== null}
  <AccountFormPanel
    mode="approve"
    account={approving}
    onclose={() => (approving = null)}
    onreject={() => {
      rejecting = approving;
      approving = null;
    }}
  />
{/if}
{#if editing !== null}
  <AccountFormPanel mode="edit" account={editing} onclose={() => (editing = null)} />
{/if}
<Dialog open={rejecting !== null} title="Not your account?" onclose={() => (rejecting = null)}>
  <p>{rejecting?.displayName} will be removed from this list. Its alerts will not count as spends.</p>
  {#snippet actions()}
    <Button variant="secondary" size="m" onclick={() => (rejecting = null)}>Keep it</Button>
    <Button variant="danger" size="m" loading={isRejecting} onclick={() => void rejectNow()}>Remove</Button>
  {/snippet}
</Dialog>

<style>
  .section-title {
    margin: 0;
    font: var(--v3-type-title-m);
  }

  .block {
    display: grid;
    gap: var(--space-12);
    padding: var(--space-20);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-xl);
    background: var(--v3-surface-1);
  }

  .helper {
    margin: 0;
    color: var(--v3-text-3);
    font: var(--v3-type-body-s);
  }

  .grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(212px, 1fr));
    gap: var(--space-20);
    margin: 0;
    padding: 0;
    list-style: none;
  }

  .tile {
    display: grid;
    gap: var(--space-12);
    padding: var(--space-16);
    border-radius: var(--radius-lg);
    color: var(--v3-text-1);
    text-decoration: none;
  }

  .tile:hover {
    background: var(--v3-surface-2);
  }

  .art {
    width: 100%;
    max-width: 240px;
    aspect-ratio: 220 / 350;
  }

  .facts {
    display: grid;
    gap: var(--space-4);
    justify-items: start;
  }

  .amount {
    font: var(--v3-type-amount-m);
  }

  .amount-small {
    font: var(--v3-type-body-l);
  }

  .line {
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }

  .rows {
    display: grid;
    margin: 0;
    padding: 0;
    list-style: none;
  }

  .row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-12);
    padding: var(--space-12) 0;
    border-bottom: 1px solid var(--v3-line-soft);
  }

  .copy {
    display: grid;
    min-width: 0;
  }

  .link {
    color: inherit;
    text-decoration: none;
  }

  .name {
    font: var(--v3-type-body-l);
  }

  .row-actions {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-8);
  }
</style>
