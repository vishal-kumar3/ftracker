<script lang="ts">
  import { organise } from "../../store/organise.svelte";
  import { bankMoneyInOut } from "../../analytics/accountMoney";
  import { categoryBurns, currentMonthBounds, istYearMonth, sumSpendByCategory, type CategoryBurn } from "../../analytics/aggregates";
  import { labelCategory } from "../../categories";
  import { formatInrMajor, formatOccurredCompact } from "../../format/money";
  import type { SyncAccount, SyncTransaction } from "../../api/types";
  import { ledger } from "../../store/ledger.svelte";
  import SpendEditPanel from "../spends/SpendEditPanel.svelte";
  import Button from "../ds/Button.svelte";
  import EmptyState from "../ds/EmptyState.svelte";
  import ProgressBar, { type ProgressTone } from "../ds/ProgressBar.svelte";
  import SpendRow from "../ds/SpendRow.svelte";

  type Props = {
    account: SyncAccount;
    view: "spends" | "in-out";
  };

  let { account, view }: Props = $props();

  const PAGE_STEP = 25;
  let shown = $state(PAGE_STEP);
  let openId: string | null = $state(null);
  const openRow: SyncTransaction | undefined = $derived(openId === null ? undefined : ledger.rows.get(openId));

  const rows: SyncTransaction[] = $derived(ledger.rowsForAccount(account.id));
  const month = $derived(currentMonthBounds());
  const moves = $derived(bankMoneyInOut(rows, month.startMs, month.endMs));
  const visible: SyncTransaction[] = $derived(rows.slice(0, shown));
  const monthName: string = new Date().toLocaleString("en-IN", { month: "long", timeZone: "Asia/Kolkata" });
  const burns: CategoryBurn[] = $derived.by(() => {
    const ym = istYearMonth(new Date());
    const spends = sumSpendByCategory(rows, month.startMs, month.endMs);
    return categoryBurns(spends, organise.budgets, new Date(), ym.year, ym.monthIndex).filter((burn) => burn.budgetMinor !== null);
  });

  function burnTone(burn: CategoryBurn): ProgressTone {
    return burn.status === "over" ? "over" : burn.status === "at_risk" ? "attention" : "neutral";
  }

  function burnPercent(burn: CategoryBurn): number {
    return burn.budgetMinor ? Math.round((burn.spentMinor / burn.budgetMinor) * 100) : 0;
  }
</script>

{#if view === "spends"}
  {#if rows.length === 0}
    <EmptyState title="No spends on this account yet" body="Approved spends from this account appear here." />
  {:else}
    <ul class="list" aria-label="Spends on this account">
      {#each visible as row (row.id)}
        <li>
          <SpendRow
            merchant={row.merchantName ?? row.descriptionRaw ?? "Unknown merchant"}
            sub={`${formatOccurredCompact(row.occurredAtEpochMs)} · ${labelCategory(row.categoryId)}`}
            categoryId={row.categoryId}
            amountMinor={row.amountMinor}
            flow={row.type === "CREDIT" ? "in" : "out"}
            onopen={() => (openId = row.id)}
          />
        </li>
      {/each}
    </ul>
    {#if rows.length > shown}
      <div class="more">
        <Button variant="secondary" size="m" onclick={() => (shown += PAGE_STEP)}>
          Show more ({rows.length - shown} left)
        </Button>
      </div>
    {/if}
  {/if}
  {#if burns.length > 0}
    <section class="burns" aria-labelledby="burn-title">
      <h3 id="burn-title" class="label">Budgets this month on this account</h3>
      <ul class="burn-list">
        {#each burns as burn (burn.categoryId)}
          <li>
            <div class="burn-head">
              <span>{labelCategory(burn.categoryId)}</span>
              <span class="tabular">{formatInrMajor(burn.spentMinor)} of {formatInrMajor(burn.budgetMinor ?? 0)}{burn.status === "over" ? " · over" : ""}</span>
            </div>
            <ProgressBar percent={burnPercent(burn)} label={`${labelCategory(burn.categoryId)} ${burnPercent(burn)}% of budget`} tone={burnTone(burn)} />
          </li>
        {/each}
      </ul>
    </section>
  {/if}
{:else}
  <section class="moves" aria-labelledby="moves-title">
    <h3 id="moves-title" class="label">Money in and out in {monthName}</h3>
    <p class="takeaway tabular">
      {formatInrMajor(moves.outMinor)} went out and {formatInrMajor(moves.inMinor)} came in this month.
    </p>
    <dl class="totals">
      <div><dt>Money out</dt><dd class="tabular">{formatInrMajor(moves.outMinor)}</dd></div>
      <div><dt>Money in</dt><dd class="tabular">{formatInrMajor(moves.inMinor)}</dd></div>
    </dl>
    <p class="helper">Moves between your own accounts count here too, but they are not spend.</p>
  </section>
{/if}

{#if openRow !== undefined && openRow.deletedAtEpochMs === null}
  <SpendEditPanel
    row={openRow}
    docked={false}
    onclose={() => (openId = null)}
    ondelete={(row: SyncTransaction) => {
      openId = null;
      ledger.scheduleDelete(row.id);
    }}
  />
{/if}

<style>
  .list {
    display: grid;
    margin: 0;
    padding: 0;
    list-style: none;
  }

  .burns {
    display: grid;
    gap: var(--space-12);
    margin-top: var(--space-16);
    padding: var(--space-20);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-lg);
    background: var(--v3-surface-1);
  }

  .burn-list {
    display: grid;
    gap: var(--space-12);
    margin: 0;
    padding: 0;
    list-style: none;
  }

  .burn-head {
    display: flex;
    flex-wrap: wrap;
    justify-content: space-between;
    gap: var(--space-8);
    font: var(--v3-type-body-m);
  }

  .more {
    display: flex;
    justify-content: center;
    padding-top: var(--space-16);
  }

  .moves {
    display: grid;
    gap: var(--space-12);
    padding: var(--space-20);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-lg);
    background: var(--v3-surface-1);
  }

  .label,
  .takeaway,
  .helper {
    margin: 0;
  }

  .label {
    font: var(--v3-type-title-m);
  }

  .takeaway {
    font: var(--v3-type-body-l);
  }

  .helper {
    color: var(--v3-text-3);
    font: var(--v3-type-body-s);
  }

  .totals {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(160px, 1fr));
    gap: var(--space-12);
    margin: 0;
  }

  .totals div {
    display: grid;
    gap: var(--space-4);
  }

  .totals dt {
    color: var(--v3-text-3);
    font: var(--v3-type-label-s);
  }

  .totals dd {
    margin: 0;
    font: var(--v3-type-amount-l);
  }
</style>
