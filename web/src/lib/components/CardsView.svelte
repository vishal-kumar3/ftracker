<script lang="ts">
  import { buildCardStack, combinedRewardsThisMonth, formatRatePct } from "../analytics/cardMetrics";
  import { buildDueTimeline, countNeedsAttentionDues } from "../analytics/dueTimeline";
  import { hrefFor } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import CardStackTile from "./CardStackTile.svelte";
  import DueTimeline from "./DueTimeline.svelte";
  import EmptyState from "./EmptyState.svelte";
  import PageHeader from "./PageHeader.svelte";

  const rows = $derived(
    buildCardStack(ledger.approvedAccounts, ledger.activeStatements, ledger.activeRows)
  );
  const needsApproval = $derived(ledger.needsApprovalAccounts);
  const combinedRewards = $derived(
    combinedRewardsThisMonth(
      ledger.activeAccounts,
      ledger.activeRewardEntries,
      ledger.activeRows,
      Date.now()
    )
  );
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
    const limitText: string = String(creditLimitMajor ?? "").trim();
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

  <section class="section-block" aria-labelledby="cards-stack-heading">
    <h2 id="cards-stack-heading" class="section-title stack-heading">Your cards</h2>
    {#if combinedRewards.returnRateBps !== null}
      <p class="section-hint tabular">
        All cards: {formatRatePct(combinedRewards.returnRateBps)}% back this month (estimate)
        {#if combinedRewards.cardsWithoutValue > 0}
          <br />
          {combinedRewards.cardsWithoutValue} card{combinedRewards.cardsWithoutValue === 1 ? "" : "s"} with
          points but no value per point {combinedRewards.cardsWithoutValue === 1 ? "is" : "are"} left out.
        {/if}
      </p>
    {/if}
    {#if rows.length === 0}
      <EmptyState
        title="No approved accounts yet"
        body="Add a card here, or approve a detected card from bank alerts."
        actionLabel="Refresh"
        onAction={() => void ledger.refresh()}
      />
    {:else}
      <ul class="stack responsive-grid">
        {#each rows as row (row.account.id)}
          <li>
            <CardStackTile {row} />
          </li>
        {/each}
      </ul>
    {/if}
  </section>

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
    border-color: color-mix(in srgb, var(--c-status-warning) 35%, transparent);
    background: color-mix(in srgb, var(--c-status-warning) 8%, var(--c-surface-raised));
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
    color: var(--c-text-secondary);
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
  }
</style>
