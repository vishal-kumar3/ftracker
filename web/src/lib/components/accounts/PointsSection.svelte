<script lang="ts">
  import { untrack } from "svelte";
  import { deletePointsEntry } from "../../accounts/accountActions";
  import { POINT_KINDS, istToday, parsePointsEntry } from "../../accounts/pointsForm";
  import {
    cardRewards,
    formatRatePct,
    latestStatementSummary,
    parsePointValueInput,
    rewardsPeriod,
    statementCost,
    type CardRewards,
  } from "../../analytics/cardMetrics";
  import { formatDateOnly, formatInrMajor } from "../../format/money";
  import type { RewardKind, SyncAccount, SyncRewardEntry, SyncStatementSummary } from "../../api/types";
  import { ledger } from "../../store/ledger.svelte";
  import Button from "../ds/Button.svelte";
  import Field from "../ds/Field.svelte";
  import Select from "../ds/Select.svelte";

  type Props = {
    account: SyncAccount;
  };

  let { account }: Props = $props();

  const KIND_LABELS: Readonly<Record<string, string>> = Object.fromEntries(POINT_KINDS.map((kind) => [kind.value, kind.label]));

  const nowMs: number = Date.now();
  const period = $derived(rewardsPeriod(account, ledger.activeStatements, nowMs));
  const entries: SyncRewardEntry[] = $derived(
    ledger.activeRewardEntries
      .filter((entry) => entry.accountId === account.id)
      .sort((a, b) => b.occurredAtEpochMs - a.occurredAtEpochMs),
  );
  const summary: CardRewards = $derived(
    cardRewards(account, entries, ledger.activeRows, period.startMs, period.endMs, nowMs),
  );
  const hasValue: boolean = $derived(account.pointValueMilliRupees !== null && account.pointValueMilliRupees !== undefined);
  const lastStatement: SyncStatementSummary | null = $derived(latestStatementSummary(account.id, ledger.statementSummaries));
  const lastCost = $derived(lastStatement === null ? null : statementCost(lastStatement, account.pointValueMilliRupees));

  function notShown(minor: number | null): string {
    return minor === null ? "Not shown" : formatInrMajor(minor);
  }

  let valueText = $state(untrack(() => (account.pointValueMilliRupees == null ? "" : String(account.pointValueMilliRupees / 1000))));
  let valueError = $state<string | null>(null);
  let isSavingValue = $state(false);
  let kind = $state<string>("EARNED");
  let pointsText = $state("");
  let dateText = $state(istToday());
  let note = $state("");
  let entryError = $state<string | null>(null);
  let isAdding = $state(false);

  async function onSaveValue(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    if (isSavingValue) return;
    const parsed: number | null | undefined = parsePointValueInput(valueText);
    if (parsed === undefined) {
      valueError = "Enter rupees per point above 0 and up to 100, with at most 3 decimals (for example 0.25). Leave blank to clear.";
      return;
    }
    valueError = null;
    isSavingValue = true;
    try {
      await ledger.setPointValue(account.id, parsed);
    } finally {
      isSavingValue = false;
    }
  }

  async function onAddEntry(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    if (isAdding) return;
    const result = parsePointsEntry({ accountId: account.id, kind: kind as RewardKind, pointsText, dateText, note });
    entryError = result.error;
    if (result.request === null) return;
    isAdding = true;
    try {
      const saved: boolean = await ledger.addRewardEntry({
        accountId: result.request.accountId,
        kind: result.request.kind,
        points: result.request.points,
        occurredAtEpochMs: result.request.occurredAtEpochMs,
        note: result.request.note ?? null,
      });
      if (saved) {
        pointsText = "";
        note = "";
      }
    } finally {
      isAdding = false;
    }
  }
</script>

<div class="rewards">
  <section class="summary" aria-label="Rewards this period">
    <p class="heading">Rewards · {period.label}</p>
    {#if summary.returnRateBps === null}
      <p class="takeaway">No eligible spend yet.</p>
    {:else}
      <p class="takeaway tabular">
        {formatRatePct(summary.returnRateBps)}% back (estimate) · {formatInrMajor(summary.cashbackMinor)} cashback +
        {formatInrMajor(summary.earnedValueMinor ?? 0)} in points on {formatInrMajor(summary.eligibleSpendMinor)} spend
      </p>
    {/if}
    {#if summary.pointsBalance === null}
      <p class="helper">No points recorded yet.</p>
    {:else}
      <p class="helper tabular">
        Earned {summary.pointsEarned.toLocaleString("en-IN")} · redeemed {summary.pointsRedeemed.toLocaleString("en-IN")} ·
        expired {summary.pointsExpired.toLocaleString("en-IN")}
      </p>
      <p class="helper tabular">
        {#if summary.balanceValueMinor !== null}
          Balance {summary.pointsBalance.toLocaleString("en-IN")} points ≈ {formatInrMajor(summary.balanceValueMinor)}
        {:else}
          Balance {summary.pointsBalance.toLocaleString("en-IN")} points · value per point not set
        {/if}
      </p>
    {/if}
    {#if summary.pointsEarned > 0 && !hasValue}
      <p class="helper">Points are left out of the rate until you set a value per point.</p>
    {/if}
    {#if lastStatement !== null && lastCost !== null}
      <p class="heading">Last statement · {formatDateOnly(lastStatement.periodStartEpochMs)} – {formatDateOnly(lastStatement.periodEndEpochMs)}</p>
      <p class="helper tabular">
        Cost of the card {notShown(lastCost.costMinor)} · interest {notShown(lastStatement.interestMinor)} · fees
        {notShown(lastStatement.feesMinor)} · GST {notShown(lastStatement.gstMinor)}
      </p>
      <p class="helper tabular">
        Back from the card {notShown(lastCost.rewardsMinor)} · cashback {notShown(lastStatement.cashbackMinor)} ·
        {#if lastStatement.pointsEarned === null}
          points Not shown
        {:else if lastCost.hasUnvaluedPoints}
          {lastStatement.pointsEarned.toLocaleString("en-IN")} {lastStatement.pointsLabel ?? "points"} earned, value per point not set
        {:else}
          {lastStatement.pointsEarned.toLocaleString("en-IN")} {lastStatement.pointsLabel ?? "points"} earned
        {/if}
      </p>
      <p class="helper">From the imported statement. Not shown means Ftracker did not find that figure on it, so the cost may be higher.</p>
    {/if}
  </section>

  <form class="form" onsubmit={(event) => void onSaveValue(event)} novalidate>
    <Field label="Value per point (₹)" inputmode="decimal" bind:value={valueText} error={valueError ?? undefined} helper="For example 0.25. Leave blank to clear." />
    <Button type="submit" variant="secondary" size="m" loading={isSavingValue}>Save value per point</Button>
  </form>

  {#if entries.length > 0}
    <ul class="entries" aria-label="Points entries">
      {#each entries.slice(0, 10) as entry (entry.id)}
        <li>
          <span class="entry-copy">
            <span class="entry-title">{KIND_LABELS[entry.kind] ?? entry.kind} · {entry.points.toLocaleString("en-IN")} points</span>
            <span class="helper tabular">{formatDateOnly(entry.occurredAtEpochMs)}{entry.note ? ` · ${entry.note}` : ""}</span>
          </span>
          <Button variant="ghost" size="m" onclick={() => void deletePointsEntry(entry)}>Delete</Button>
        </li>
      {/each}
    </ul>
  {/if}

  <form class="form" onsubmit={(event) => void onAddEntry(event)} novalidate>
    <p class="heading">Add points</p>
    <Select id="points-kind" label="Kind" bind:value={kind} options={POINT_KINDS} />
    <Field label="Points" inputmode="numeric" bind:value={pointsText} error={entryError ?? undefined} />
    <Field label="Date" type="date" bind:value={dateText} />
    <Field label="Note (optional)" bind:value={note} />
    <Button type="submit" variant="secondary" size="m" loading={isAdding}>Add points</Button>
  </form>
</div>

<style>
  .rewards,
  .summary,
  .form {
    display: grid;
    gap: var(--space-12);
  }

  .heading,
  .takeaway,
  .helper {
    margin: 0;
  }

  .heading {
    font: var(--v3-type-label-m);
  }

  .takeaway {
    font: var(--v3-type-body-l);
  }

  .helper {
    color: var(--v3-text-3);
    font: var(--v3-type-body-s);
  }

  .entries {
    display: grid;
    margin: 0;
    padding: 0;
    list-style: none;
  }

  .entries li {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-12);
    padding: var(--space-12) 0;
    border-bottom: 1px solid var(--v3-line-soft);
  }

  .entry-copy {
    display: grid;
    min-width: 0;
  }

  .entry-title {
    font: var(--v3-type-body-l);
  }
</style>
