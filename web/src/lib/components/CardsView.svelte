<script lang="ts">
  import { buildCardStack } from "../analytics/cardMetrics";
  import { buildDueTimeline, countNeedsAttentionDues } from "../analytics/dueTimeline";
  import { formatInrMajor, formatOccurredAt } from "../format/money";
  import { hrefFor } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import DueTimeline from "./DueTimeline.svelte";
  import EmptyState from "./EmptyState.svelte";
  import PageHeader from "./PageHeader.svelte";

  const rows = $derived(
    buildCardStack(ledger.approvedAccounts, ledger.activeStatements, ledger.activeRows)
  );
  const needsApproval = $derived(ledger.needsApprovalAccounts);
  const dueAttention = $derived(
    countNeedsAttentionDues(buildDueTimeline(ledger.activeStatements, ledger.activeAccounts))
  );

  let showAdd = $state(false);
  let displayName = $state("");
  let bankCode = $state("");
  let kind = $state("CREDIT_CARD");
  let lastDigits = $state("");
  let creditLimitMajor = $state("");
  let isSaving = $state(false);

  async function onCreate(event: Event): Promise<void> {
    event.preventDefault();
    const name: string = displayName.trim();
    const bank: string = bankCode.trim().toUpperCase();
    const digits: string = lastDigits.trim();
    if (name.length === 0 || bank.length === 0 || !/^[0-9]{3,6}$/.test(digits) || isSaving) {
      return;
    }
    let creditLimitMinor: number | null = null;
    const limitText: string = creditLimitMajor.trim();
    if (limitText !== "") {
      const major: number = Number(limitText);
      if (!Number.isFinite(major) || major < 0) {
        return;
      }
      creditLimitMinor = Math.round(major * 100);
    }
    isSaving = true;
    try {
      await ledger.createAccount({
        displayName: name,
        kind,
        bankCode: bank,
        lastDigits: digits,
        creditLimitMinor,
        rewardBaseBps: null,
      });
      displayName = "";
      bankCode = "";
      lastDigits = "";
      creditLimitMajor = "";
      kind = "CREDIT_CARD";
      showAdd = false;
    } finally {
      isSaving = false;
    }
  }
</script>

<section>
  <PageHeader
    title="Cards"
    description="Accounts, utilization, due dates, and estimated rewards."
  >
    {#snippet actions()}
      <button type="button" class="btn btn-secondary" onclick={() => (showAdd = !showAdd)}>
        {showAdd ? "Cancel" : "Add card"}
      </button>
    {/snippet}
  </PageHeader>

  {#if showAdd}
    <form class="add-form panel" onsubmit={(event) => void onCreate(event)}>
      <label class="field">
        <span>Display name</span>
        <input type="text" bind:value={displayName} required maxlength="80" />
      </label>
      <label class="field">
        <span>Bank or card company</span>
        <input type="text" bind:value={bankCode} required maxlength="32" />
      </label>
      <label class="field">
        <span>Type</span>
        <select bind:value={kind}>
          <option value="CREDIT_CARD">Credit card</option>
          <option value="DEBIT_CARD">Debit card</option>
          <option value="BANK">Bank account</option>
        </select>
      </label>
      <label class="field">
        <span>Last 4 digits</span>
        <input type="text" inputmode="numeric" bind:value={lastDigits} required pattern={"[0-9]{3,6}"} maxlength="6" />
      </label>
      <label class="field">
        <span>Credit limit (₹, optional)</span>
        <input type="number" min="0" step="1" bind:value={creditLimitMajor} />
      </label>
      <button type="submit" class="btn btn-primary" disabled={isSaving}>
        {isSaving ? "Adding…" : "Add card"}
      </button>
    </form>
  {/if}

  {#if needsApproval.length > 0}
    <div class="needs panel" role="region" aria-label="Cards that need approval">
      <h2 class="section-title">Needs approval</h2>
      <p class="section-hint">New cards from bank alerts — approve before their transactions appear in Review.</p>
      <ul>
        {#each needsApproval as account (account.id)}
          <li>
            <div>
              <strong>{account.displayName}</strong>
              <span class="meta">
                {account.bankCode ?? "Unknown"}
                {#if account.lastDigits}
                  · ••••{account.lastDigits}
                {/if}
                · {account.kind.replaceAll("_", " ").toLowerCase()}
              </span>
            </div>
            <div class="actions">
              <a class="btn btn-primary" href={hrefFor({ name: "card", accountId: account.id })}
                >Approve</a
              >
              <button
                type="button"
                class="btn btn-ghost"
                onclick={() => void ledger.rejectAccount(account.id)}
              >
                Reject
              </button>
            </div>
          </li>
        {/each}
      </ul>
    </div>
  {/if}

  <section class="section-block dues" aria-labelledby="dues-heading">
    <h2 id="dues-heading" class="section-title">Due timeline</h2>
    <p class="section-hint">
      {#if dueAttention > 0}
        {dueAttention} statement{dueAttention === 1 ? "" : "s"} need attention. Mark paid when you
        clear a bill outside the app — Ftracker does not pay banks.
      {:else}
        Grouped by overdue, due soon, later, and paid. Mark paid when you clear a bill outside the
        app — Ftracker does not pay banks.
      {/if}
    </p>
    <DueTimeline />
  </section>

  <h2 class="section-title stack-heading">Your cards</h2>

  {#if rows.length === 0}
    <EmptyState
      title="No approved accounts yet"
      body="Add a card here, or approve a detected card from bank alerts."
      actionLabel="Refresh"
      onAction={() => void ledger.refresh()}
    />
  {:else}
    <ul class="stack">
      {#each rows as row (row.account.id)}
        <li class="panel card-item">
          <a class="card-link" href={hrefFor({ name: "card", accountId: row.account.id })}>
            <div class="title">
              <strong>{row.account.displayName}</strong>
              <span class="kind">{row.account.kind.replaceAll("_", " ")}</span>
            </div>
            <dl>
              {#if row.outstandingMinor !== null}
                <div>
                  <dt>Outstanding</dt>
                  <dd>{formatInrMajor(row.outstandingMinor)}</dd>
                </div>
              {/if}
              {#if row.utilizationPct !== null}
                <div>
                  <dt>Utilization</dt>
                  <dd>{row.utilizationPct}%</dd>
                </div>
              {/if}
              {#if row.nextDueEpochMs !== null}
                <div>
                  <dt>Next due</dt>
                  <dd>{formatOccurredAt(row.nextDueEpochMs)} · {row.nextDueStatus}</dd>
                </div>
              {/if}
              <div>
                <dt>Est. rewards MTD</dt>
                <dd>{formatInrMajor(row.estimatedRewardsMtdMinor)}</dd>
              </div>
            </dl>
            {#if row.utilizationPct !== null}
              <div
                class="bar"
                role="meter"
                aria-valuemin="0"
                aria-valuemax="100"
                aria-valuenow={row.utilizationPct}
                aria-label="Credit utilization"
              >
                <span style={`width: ${Math.min(100, row.utilizationPct)}%`}></span>
              </div>
            {/if}
          </a>
        </li>
      {/each}
    </ul>
  {/if}
</section>

<style>
  .add-form {
    display: grid;
    gap: calc(var(--space) * 1.5);
    max-width: 32rem;
    margin-bottom: calc(var(--space) * 3);
  }

  .add-form .btn-primary {
    justify-self: start;
  }

  .needs {
    margin-bottom: calc(var(--space) * 3);
    border-color: color-mix(in srgb, var(--warning) 35%, transparent);
    background: color-mix(in srgb, var(--warning) 8%, var(--brand-surface-elevated));
  }

  .needs ul {
    list-style: none;
    margin: 0;
    padding: 0;
    display: grid;
    gap: calc(var(--space) * 1.25);
  }

  .needs li {
    display: flex;
    flex-wrap: wrap;
    justify-content: space-between;
    gap: var(--space);
    align-items: center;
  }

  .meta {
    display: block;
    color: var(--brand-on-surface-variant);
    font-size: 0.85rem;
  }

  .actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space);
    align-items: center;
  }

  .stack-heading {
    margin-bottom: calc(var(--space) * 1.5);
  }

  .stack {
    list-style: none;
    margin: 0;
    padding: 0;
    display: grid;
    gap: calc(var(--space) * 1.5);
  }

  .card-item {
    padding: calc(var(--space) * 2);
  }

  .card-link {
    display: block;
    color: inherit;
    text-decoration: none;
  }

  .card-link:hover .title strong {
    color: var(--brand-primary);
  }

  .title {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space);
    align-items: baseline;
  }

  .kind {
    color: var(--brand-on-surface-variant);
    font-size: 0.85rem;
    text-transform: lowercase;
  }

  dl {
    display: grid;
    gap: var(--space);
    margin: calc(var(--space) * 1.5) 0;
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
</style>
