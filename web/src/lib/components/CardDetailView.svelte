<script lang="ts">
  import {
    categoryBurns,
    currentMonthBounds,
    sumSpendByCategory,
  } from "../analytics/aggregates";
  import {
    estimateRewardsMinor,
    outstandingForAccount,
  } from "../analytics/cardMetrics";
  import { accountNeedsApproval } from "../accounts/accountSetup";
  import { loadBudgets } from "../budgets/categoryBudgets";
  import { formatInrMajor, formatOccurredAt } from "../format/money";
  import { hrefFor } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import AccountEditForm from "./AccountEditForm.svelte";
  import BurnTable from "./BurnTable.svelte";
  import EmptyState from "./EmptyState.svelte";
  import TransactionRow from "./TransactionRow.svelte";

  type Props = {
    accountId: string;
  };

  let { accountId }: Props = $props();

  const now = new Date();
  const current = currentMonthBounds(now);

  const account = $derived(ledger.accounts.get(accountId) ?? null);
  const scoped = $derived(ledger.rowsForAccount(accountId));
  const statements = $derived(
    ledger.activeStatements
      .filter((row) => row.accountId === accountId)
      .sort((a, b) => b.dueDateEpochMs - a.dueDateEpochMs)
  );
  const budgets = $derived(loadBudgets());
  const spends = $derived(sumSpendByCategory(scoped, current.startMs, current.endMs));
  const burns = $derived(
    categoryBurns(spends, budgets, now, now.getFullYear(), now.getMonth())
  );
  const due = $derived(
    account !== null
      ? outstandingForAccount(account, ledger.activeStatements)
      : { outstandingMinor: null, nextDueEpochMs: null, nextDueStatus: null }
  );
  const utilizationPct = $derived.by(() => {
    if (
      account === null ||
      account.kind !== "CREDIT_CARD" ||
      account.creditLimitMinor === null ||
      account.creditLimitMinor <= 0 ||
      due.outstandingMinor === null
    ) {
      return null;
    }
    return Math.round((due.outstandingMinor / account.creditLimitMinor) * 100);
  });
  const rewardsMtd = $derived(
    account !== null
      ? estimateRewardsMinor(account, ledger.activeRows, current.startMs, current.endMs)
      : 0
  );
  const needsApproval = $derived(account !== null && accountNeedsApproval(account));
  let isApproving = $state(false);
  let approveName = $state("");
  let approveLimit = $state("");
  let syncedApproveId = $state<string | null>(null);

  $effect(() => {
    if (account === null || syncedApproveId === account.id) {
      return;
    }
    approveName = account.displayName;
    approveLimit =
      account.creditLimitMinor !== null ? String(account.creditLimitMinor / 100) : "";
    syncedApproveId = account.id;
  });

  async function onApprove(event: Event): Promise<void> {
    event.preventDefault();
    if (account === null || isApproving) {
      return;
    }
    const name: string = approveName.trim();
    if (name.length === 0) {
      return;
    }
    let creditLimitMinor: number | null = null;
    const limitText: string = approveLimit.trim();
    if (limitText !== "") {
      const major: number = Number(limitText);
      if (!Number.isFinite(major) || major < 0) {
        return;
      }
      creditLimitMinor = Math.round(major * 100);
    }
    isApproving = true;
    try {
      await ledger.approveAccount(account.id, {
        displayName: name,
        creditLimitMinor,
        rewardBaseBps: account.rewardBaseBps,
      });
    } finally {
      isApproving = false;
    }
  }
</script>

{#if account === null || account.deletedAtEpochMs !== null}
  <EmptyState
    title="Card not found"
    body="This account is missing or was removed. Refresh after syncing from the phone."
    actionLabel="Back to cards"
    onAction={() => {
      window.location.hash = hrefFor({ name: "cards" });
    }}
  />
{:else}
  <section>
    <p class="back">
      <a href={hrefFor({ name: "cards" })}>← Cards</a>
    </p>
    <header>
      <h1>{account.displayName}</h1>
      <p class="meta">
        {account.kind.replaceAll("_", " ").toLowerCase()}
        {#if account.lastDigits}
          · ••••{account.lastDigits}
        {/if}
        {#if account.bankCode}
          · {account.bankCode}
        {/if}
      </p>
    </header>

    {#if needsApproval}
      <div class="banner" role="status">
        <p>
          Approve this card before its transactions appear in Review.
          {#if account.bankCode}
            Company: {account.bankCode}.
          {/if}
          {#if account.lastDigits}
            Number: ••••{account.lastDigits}.
          {/if}
        </p>
        <form class="approve-form" onsubmit={(event) => void onApprove(event)}>
          <label>
            <span>Display name</span>
            <input type="text" bind:value={approveName} required maxlength="80" />
          </label>
          <label>
            <span>Credit limit (₹, optional)</span>
            <input type="number" min="0" step="1" bind:value={approveLimit} />
          </label>
          <div class="approve-actions">
            <button type="submit" disabled={isApproving || approveName.trim().length === 0}>
              {isApproving ? "Approving…" : "Approve card"}
            </button>
            <button
              type="button"
              class="reject"
              disabled={isApproving}
              onclick={() => void ledger.rejectAccount(account.id)}
            >
              Reject
            </button>
          </div>
        </form>
      </div>
    {/if}

    <h2>Summary</h2>
    <dl class="metrics">
      {#if due.outstandingMinor !== null}
        <div>
          <dt>Outstanding</dt>
          <dd>{formatInrMajor(due.outstandingMinor)}</dd>
        </div>
      {/if}
      {#if utilizationPct !== null}
        <div>
          <dt>Utilization</dt>
          <dd>{utilizationPct}%</dd>
        </div>
      {/if}
      {#if due.nextDueEpochMs !== null}
        <div>
          <dt>Next due</dt>
          <dd>{formatOccurredAt(due.nextDueEpochMs)} · {due.nextDueStatus}</dd>
        </div>
      {/if}
      <div>
        <dt>Est. rewards MTD</dt>
        <dd>{formatInrMajor(rewardsMtd)}</dd>
      </div>
      <div>
        <dt>Transactions</dt>
        <dd>{scoped.length}</dd>
      </div>
    </dl>
    {#if utilizationPct !== null}
      <div
        class="bar"
        role="meter"
        aria-valuemin="0"
        aria-valuemax="100"
        aria-valuenow={utilizationPct}
        aria-label="Credit utilization"
      >
        <span style={`width: ${Math.min(100, utilizationPct)}%`}></span>
      </div>
    {/if}

    <h2>Budgets this month</h2>
    <p class="hint">Showing this card’s spend against your global category budgets.</p>
    {#if budgets.length === 0}
      <p class="hint">
        <a href={hrefFor({ name: "budgets" })}>Set category budgets</a> to track burn on this card.
      </p>
    {:else}
      <BurnTable {burns} />
    {/if}

    <h2>Activity</h2>
    {#if scoped.length === 0}
      <EmptyState
        title="No transactions on this card"
        body="Approve alerts linked to this card on the phone, then refresh."
        actionLabel="Refresh"
        onAction={() => void ledger.refresh()}
      />
    {:else}
      <div class="list">
        {#each scoped as row (row.id)}
          <TransactionRow
            {row}
            showCategoryPicker
            linkAccount={false}
            onCategoryChange={(categoryId) => void ledger.setCategory(row.id, categoryId)}
            onDelete={() => ledger.scheduleDelete(row.id)}
          />
        {/each}
      </div>
    {/if}

    <h2>Statements</h2>
    {#if statements.length === 0}
      <p class="hint">No statement alerts captured for this card yet.</p>
    {:else}
      <ul class="statements">
        {#each statements as row (row.id)}
          <li>
            <div>
              <strong>{formatInrMajor(row.totalDueMinor)}</strong>
              <span class="status">{row.status}</span>
            </div>
            <p>
              Due {formatOccurredAt(row.dueDateEpochMs)}
              · Paid {formatInrMajor(row.paidMinor)}
              {#if row.minimumDueMinor !== null}
                · Min {formatInrMajor(row.minimumDueMinor)}
              {/if}
            </p>
          </li>
        {/each}
      </ul>
    {/if}

    <h2>Settings</h2>
    {#if !needsApproval}
      <AccountEditForm {account} />
    {:else}
      <p class="hint">Approve this card first to edit rewards and archive settings.</p>
    {/if}
  </section>
{/if}

<style>
  .back {
    margin: 0 0 calc(var(--space) * 2);
  }

  .back a {
    color: var(--brand-on-surface-variant);
    text-decoration: none;
  }

  .back a:hover {
    color: var(--brand-primary);
  }

  header {
    margin-bottom: calc(var(--space) * 2);
  }

  h1 {
    margin: 0 0 var(--space);
    font-size: 1.5rem;
    font-weight: 600;
  }

  .meta {
    margin: 0;
    color: var(--brand-on-surface-variant);
    text-transform: lowercase;
  }

  .banner {
    margin: 0 0 calc(var(--space) * 2);
    padding: calc(var(--space) * 1.5);
    border: 1px solid color-mix(in srgb, var(--warning, #b8860b) 40%, transparent);
    border-radius: 4px;
    background: color-mix(in srgb, var(--warning, #b8860b) 8%, transparent);
  }

  .banner p {
    margin: 0 0 calc(var(--space) * 1.5);
  }

  .approve-form {
    display: grid;
    gap: calc(var(--space) * 1.5);
    max-width: 28rem;
  }

  .approve-form label {
    display: grid;
    gap: calc(var(--space) * 0.5);
  }

  .approve-form label span {
    color: var(--brand-on-surface-variant);
    font-size: 0.85rem;
  }

  .approve-form input {
    padding: calc(var(--space) * 1.25) calc(var(--space) * 1.5);
    border: 1px solid var(--border);
    border-radius: 4px;
    background: var(--brand-surface);
    color: inherit;
    font: inherit;
  }

  .approve-actions {
    display: flex;
    gap: calc(var(--space) * 1.5);
    align-items: center;
  }

  .approve-actions button[type="submit"] {
    padding: calc(var(--space) * 1.25) calc(var(--space) * 2);
    border: none;
    border-radius: 4px;
    background: var(--brand-primary);
    color: var(--brand-on-primary, #fff);
    font: inherit;
  }

  .approve-actions .reject {
    padding: 0;
    border: none;
    background: none;
    color: var(--brand-primary);
    font: inherit;
    cursor: pointer;
  }

  h2 {
    margin: calc(var(--space) * 4) 0 calc(var(--space) * 1.5);
    font-size: 1.05rem;
  }

  .hint {
    margin: 0 0 calc(var(--space) * 1.5);
    color: var(--brand-on-surface-variant);
  }

  .hint a {
    color: var(--brand-primary);
  }

  .metrics {
    display: grid;
    gap: var(--space);
    margin: 0;
    grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
  }

  dt {
    color: var(--brand-on-surface-variant);
    font-size: 0.8rem;
  }

  dd {
    margin: 0;
    font-variant-numeric: tabular-nums;
  }

  .bar {
    margin-top: calc(var(--space) * 1.5);
    height: 6px;
    background: var(--border);
    border-radius: 2px;
    overflow: hidden;
  }

  .bar span {
    display: block;
    height: 100%;
    background: var(--brand-primary);
  }

  .statements {
    list-style: none;
    margin: 0;
    padding: 0;
  }

  .statements li {
    padding: calc(var(--space) * 1.5) 0;
    border-bottom: 1px solid var(--border);
  }

  .statements p {
    margin: calc(var(--space) * 0.5) 0 0;
    color: var(--brand-on-surface-variant);
    font-size: 0.85rem;
  }

  .status {
    margin-left: var(--space);
    color: var(--brand-on-surface-variant);
    font-size: 0.85rem;
    text-transform: lowercase;
  }
</style>
