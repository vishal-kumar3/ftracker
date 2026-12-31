<script lang="ts">
  import {
    categoryBurns,
    currentMonthBounds,
    istYearMonth,
    sumSpendByCategory,
  } from "../analytics/aggregates";
  import { buildCardStack, type CardStackRow } from "../analytics/cardMetrics";
  import { accountNeedsApproval } from "../accounts/accountSetup";
  import { loadBudgets } from "../budgets/categoryBudgets";
  import { formatInrMajor } from "../format/money";
  import { hrefFor, navigate } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import { paginate } from "../ui/paginate";
  import AccountEditForm from "./AccountEditForm.svelte";
  import BurnTable from "./BurnTable.svelte";
  import CardStackTile from "./CardStackTile.svelte";
  import DueTimeline from "./DueTimeline.svelte";
  import EmptyState from "./EmptyState.svelte";
  import PageHeader from "./PageHeader.svelte";
  import PaginationBar from "./PaginationBar.svelte";
  import RewardsBlock from "./RewardsBlock.svelte";
  import TransactionRow from "./TransactionRow.svelte";

  type Props = {
    accountId: string;
  };

  let { accountId }: Props = $props();

  const PAGE_SIZE = 25;
  const now = new Date();
  const istNow = istYearMonth(now);
  const current = currentMonthBounds(now);

  let page = $state(1);
  const account = $derived(ledger.accounts.get(accountId) ?? null);
  const scoped = $derived(ledger.rowsForAccount(accountId));
  const paged = $derived(paginate(scoped, page, PAGE_SIZE));
  const budgets = $derived(loadBudgets());
  const spends = $derived(sumSpendByCategory(scoped, current.startMs, current.endMs));
  const burns = $derived(
    categoryBurns(spends, budgets, now, istNow.year, istNow.monthIndex)
  );
  const stackRow: CardStackRow | null = $derived.by(() => {
    if (account === null || account.deletedAtEpochMs !== null) {
      return null;
    }
    return (
      buildCardStack([account], ledger.activeStatements, ledger.activeRows, now)[0] ?? null
    );
  });
  const needsApproval = $derived(account !== null && accountNeedsApproval(account));
  const description: string = $derived.by(() => {
    if (account === null) {
      return "";
    }
    const parts: string[] = [account.kind.replaceAll("_", " ").toLowerCase()];
    if (account.lastDigits) {
      parts.push(`••••${account.lastDigits}`);
    }
    if (account.bankCode) {
      parts.push(account.bankCode);
    }
    return parts.join(" · ");
  });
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

  $effect(() => {
    accountId;
    page = 1;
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
    const limitText: string = String(approveLimit ?? "").trim();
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
    onAction={() => navigate({ name: "cards" })}
  />
{:else}
  <section>
    <p class="back">
      <a class="btn btn-ghost" href={hrefFor({ name: "cards" })}>← Cards</a>
    </p>

    <PageHeader title={account.displayName} {description} />

    {#if needsApproval}
      <div class="banner panel" role="status">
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
          <label class="field">
            <span>Display name</span>
            <input type="text" bind:value={approveName} required maxlength="80" />
          </label>
          <label class="field">
            <span>Credit limit (₹, optional)</span>
            <input type="number" min="0" step="1" bind:value={approveLimit} />
          </label>
          <div class="approve-actions">
            <button
              type="submit"
              class="btn btn-primary"
              disabled={isApproving || approveName.trim().length === 0}
            >
              {isApproving ? "Approving…" : "Approve card"}
            </button>
            <button
              type="button"
              class="btn btn-ghost"
              disabled={isApproving}
              onclick={() => void ledger.rejectAccount(account.id)}
            >
              Reject
            </button>
          </div>
        </form>
      </div>
    {/if}

    {#if stackRow !== null}
      <div class="section-block">
        <h2 class="section-title">Summary</h2>
        <CardStackTile row={stackRow} asLink={false} />
        <p class="aside">
          {scoped.length} transaction{scoped.length === 1 ? "" : "s"}
          {#if stackRow.estimatedRewardsMtdMinor > 0}
            · Est. rewards MTD {formatInrMajor(stackRow.estimatedRewardsMtdMinor)}
          {/if}
        </p>
      </div>
    {/if}

    {#if account.kind === "CREDIT_CARD" && !needsApproval}
      <RewardsBlock {account} />
    {/if}

    <section class="section-block">
      <h2 class="section-title">Budgets this month</h2>
      <p class="section-hint">This card’s spend against your global category budgets.</p>
      {#if budgets.length === 0}
        <p class="section-hint">
          <a href={hrefFor({ name: "organise", tab: "budgets" })}>Set category budgets</a> to track burn on this card.
        </p>
      {:else}
        <BurnTable {burns} />
      {/if}
    </section>

    <section class="section-block">
      <h2 class="section-title">Activity</h2>
      {#if scoped.length === 0}
        <EmptyState
          title="No transactions on this card"
          body="Approve alerts linked to this card on the phone, then refresh."
          actionLabel="Refresh"
          onAction={() => void ledger.refresh()}
        />
      {:else}
        <div class="list-stack panel list">
          {#each paged.items as row (row.id)}
            <TransactionRow
              {row}
              showCategoryPicker
              linkAccount={false}
              onCategoryChange={(categoryId) => void ledger.setCategory(row.id, categoryId)}
              onDelete={() => ledger.scheduleDelete(row.id)}
            />
          {/each}
          <PaginationBar
            page={paged.page}
            pageCount={paged.pageCount}
            from={paged.from}
            to={paged.to}
            total={paged.total}
            label="Card activity pagination"
            onPageChange={(next) => {
              page = next;
            }}
          />
        </div>
      {/if}
    </section>

    <section class="section-block">
      <h2 class="section-title">Statements</h2>
      <p class="section-hint">
        Mark paid when you clear a bill outside the app. Ftracker does not process payments.
      </p>
      <DueTimeline accountId={account.id} />
    </section>

    <section class="section-block">
      <h2 class="section-title">Settings</h2>
      {#if !needsApproval}
        <AccountEditForm {account} />
      {:else}
        <p class="section-hint">Approve this card first to edit rewards and archive settings.</p>
      {/if}
    </section>
  </section>
{/if}

<style>
  .back {
    margin: 0 0 calc(var(--space) * 1.5);
  }

  .banner {
    margin: 0 0 calc(var(--space) * 3);
    border-color: color-mix(in srgb, var(--c-status-warning) 40%, transparent);
    background: color-mix(in srgb, var(--c-status-warning) 8%, var(--c-surface-raised));
  }

  .banner p {
    margin: 0 0 calc(var(--space) * 1.5);
  }

  .approve-form {
    display: grid;
    gap: calc(var(--space) * 1.5);
    max-width: 28rem;
  }

  .approve-actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space);
    align-items: center;
  }

  .aside {
    margin: calc(var(--space) * 1.25) 0 0;
    color: var(--c-text-secondary);
    font-size: 0.9rem;
  }

  .list {
    padding: calc(var(--space) * 0.5) calc(var(--space) * 2);
  }
</style>
