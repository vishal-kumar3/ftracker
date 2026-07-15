<script lang="ts">
  import { buildCardStack } from "../analytics/cardMetrics";
  import { buildDueTimeline, countNeedsAttentionDues } from "../analytics/dueTimeline";
  import { formatInrMajor, formatOccurredAt } from "../format/money";
  import { hrefFor } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import DueTimeline from "./DueTimeline.svelte";
  import EmptyState from "./EmptyState.svelte";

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
  <header>
    <h1>Cards</h1>
    <p>Accounts, utilization, due dates, and estimated rewards.</p>
    <button type="button" class="add-toggle" onclick={() => (showAdd = !showAdd)}>
      {showAdd ? "Cancel" : "Add card"}
    </button>
  </header>

  {#if showAdd}
    <form class="add-form" onsubmit={(event) => void onCreate(event)}>
      <label>
        <span>Display name</span>
        <input type="text" bind:value={displayName} required maxlength="80" />
      </label>
      <label>
        <span>Bank or card company</span>
        <input type="text" bind:value={bankCode} required maxlength="32" />
      </label>
      <label>
        <span>Type</span>
        <select bind:value={kind}>
          <option value="CREDIT_CARD">Credit card</option>
          <option value="DEBIT_CARD">Debit card</option>
          <option value="BANK">Bank account</option>
        </select>
      </label>
      <label>
        <span>Last 4 digits</span>
        <input type="text" inputmode="numeric" bind:value={lastDigits} required pattern={"[0-9]{3,6}"} maxlength="6" />
      </label>
      <label>
        <span>Credit limit (₹, optional)</span>
        <input type="number" min="0" step="1" bind:value={creditLimitMajor} />
      </label>
      <button type="submit" disabled={isSaving}>
        {isSaving ? "Adding…" : "Add card"}
      </button>
    </form>
  {/if}

  {#if needsApproval.length > 0}
    <div class="needs" role="region" aria-label="Cards that need approval">
      <h2>Needs approval</h2>
      <p class="hint">New cards from bank alerts — approve before their transactions appear in Review.</p>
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
              <a href={hrefFor({ name: "card", accountId: account.id })}>Approve</a>
              <button type="button" class="link" onclick={() => void ledger.rejectAccount(account.id)}>
                Reject
              </button>
            </div>
          </li>
        {/each}
      </ul>
    </div>
  {/if}

  <section class="dues" aria-labelledby="dues-heading">
    <h2 id="dues-heading">Due timeline</h2>
    <p class="hint">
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

  <h2 class="stack-heading">Cards</h2>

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
        <li>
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
  header {
    margin-bottom: calc(var(--space) * 2);
  }

  h1 {
    margin: 0 0 var(--space);
    font-size: 1.4rem;
    font-weight: 600;
  }

  header p {
    margin: 0;
    color: var(--brand-on-surface-variant);
  }

  .add-toggle {
    margin-top: calc(var(--space) * 1.5);
    padding: 0;
    border: none;
    background: none;
    color: var(--brand-primary);
    font: inherit;
    cursor: pointer;
  }

  .add-form {
    display: grid;
    gap: calc(var(--space) * 1.5);
    max-width: 28rem;
    margin-bottom: calc(var(--space) * 3);
  }

  .add-form label {
    display: grid;
    gap: calc(var(--space) * 0.5);
  }

  .add-form label span {
    color: var(--brand-on-surface-variant);
    font-size: 0.85rem;
  }

  .add-form input,
  .add-form select {
    padding: calc(var(--space) * 1.25) calc(var(--space) * 1.5);
    border: 1px solid var(--border);
    border-radius: 4px;
    background: var(--brand-surface);
    color: inherit;
    font: inherit;
  }

  .add-form button[type="submit"] {
    justify-self: start;
    padding: calc(var(--space) * 1.25) calc(var(--space) * 2);
    border: none;
    border-radius: 4px;
    background: var(--brand-primary);
    color: var(--brand-on-primary, #fff);
    font: inherit;
  }

  .needs {
    margin-bottom: calc(var(--space) * 3);
    padding: calc(var(--space) * 2);
    border: 1px solid color-mix(in srgb, var(--warning, #b8860b) 35%, transparent);
    border-radius: 4px;
    background: color-mix(in srgb, var(--warning, #b8860b) 8%, transparent);
  }

  .needs h2 {
    margin: 0 0 var(--space);
    font-size: 1rem;
  }

  .hint {
    margin: 0 0 calc(var(--space) * 1.5);
    color: var(--brand-on-surface-variant);
    font-size: 0.9rem;
  }

  .needs ul {
    list-style: none;
    margin: 0;
    padding: 0;
    display: grid;
    gap: var(--space);
  }

  .needs li {
    display: flex;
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
    gap: calc(var(--space) * 1.5);
    align-items: center;
  }

  .needs a,
  .link {
    color: var(--brand-primary);
  }

  .link {
    padding: 0;
    border: none;
    background: none;
    font: inherit;
    cursor: pointer;
  }

  .dues {
    margin-bottom: calc(var(--space) * 4);
  }

  .dues h2,
  .stack-heading {
    margin: 0 0 var(--space);
    font-size: 1rem;
  }

  .stack {
    list-style: none;
    margin: 0;
    padding: 0;
    display: grid;
    gap: calc(var(--space) * 2);
  }

  li {
    padding-bottom: calc(var(--space) * 2);
    border-bottom: 1px solid var(--border);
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
    background: var(--brand-primary, #3b5bdb);
  }
</style>
