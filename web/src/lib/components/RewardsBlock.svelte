<script lang="ts">
  import type { RewardKind, SyncAccount, SyncRewardEntry } from "../api/types";
  import { istDayStartMs } from "../analytics/aggregates";
  import {
    cardRewards,
    formatRatePct,
    latestStatementSummary,
    parsePointValueInput,
    pointsValueMinor,
    rewardsPeriod,
    statementCost,
    type CardRewards,
  } from "../analytics/cardMetrics";
  import { istDateIso } from "../analytics/spendComparison";
  import { formatDateOnly, formatInrMajor } from "../format/money";
  import { ledger } from "../store/ledger.svelte";

  type Props = {
    account: SyncAccount;
  };

  let { account }: Props = $props();

  const KIND_LABELS: Record<RewardKind, string> = {
    EARNED: "Earned",
    REDEEMED: "Redeemed",
    EXPIRED: "Expired",
    BALANCE: "Statement balance",
  };
  const MAX_POINTS = 100_000_000;

  const nowMs: number = Date.now();
  const period = $derived(rewardsPeriod(account, ledger.activeStatements, nowMs));
  const entries: SyncRewardEntry[] = $derived(
    ledger.activeRewardEntries
      .filter((e) => e.accountId === account.id)
      .sort((a, b) => b.occurredAtEpochMs - a.occurredAtEpochMs)
  );
  const summary: CardRewards = $derived(
    cardRewards(account, entries, ledger.activeRows, period.startMs, period.endMs, nowMs)
  );
  const hasValue: boolean = $derived(
    account.pointValueMilliRupees !== null && account.pointValueMilliRupees !== undefined
  );

  const lastStatement = $derived(latestStatementSummary(account.id, ledger.statementSummaries));
  const lastCost = $derived(
    lastStatement === null ? null : statementCost(lastStatement, account.pointValueMilliRupees)
  );

  function moneyOrNotShown(minor: number | null): string {
    return minor === null ? "Not shown" : formatInrMajor(minor);
  }

  function pts(n: number): string {
    return n.toLocaleString("en-IN");
  }

  function kindLabel(kind: string): string {
    return KIND_LABELS[kind as RewardKind] ?? kind;
  }

  // --- point value form ---
  let valueText = $state("");
  let valueError = $state<string | null>(null);
  let isSavingValue = $state(false);
  let syncedValueKey = $state<string | null>(null);

  $effect(() => {
    const key: string = `${account.id}:${account.pointValueMilliRupees ?? ""}`;
    if (syncedValueKey === key) {
      return;
    }
    const milli: number | null = account.pointValueMilliRupees ?? null;
    valueText = milli === null ? "" : String(milli / 1000);
    syncedValueKey = key;
  });

  async function onSaveValue(event: Event): Promise<void> {
    event.preventDefault();
    if (isSavingValue) {
      return;
    }
    const parsed: number | null | undefined = parsePointValueInput(String(valueText ?? ""));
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

  // --- add points form ---
  let kind = $state<RewardKind>("EARNED");
  let pointsText = $state("");
  let dateText = $state(istDateIso(Date.now()));
  let noteText = $state("");
  let addError = $state<string | null>(null);
  let isAdding = $state(false);

  /** Today keeps the current time so same-day entries stay in order; past days use the IST day start. */
  function occurredAtFor(iso: string): number | null {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(iso)) {
      return null;
    }
    if (iso === istDateIso(Date.now())) {
      return Date.now();
    }
    const [y, m, d] = iso.split("-").map(Number);
    return istDayStartMs(y, m - 1, d);
  }

  async function onAdd(event: Event): Promise<void> {
    event.preventDefault();
    if (isAdding) {
      return;
    }
    const raw: string = String(pointsText ?? "").trim();
    const points: number = Number(raw);
    const min: number = kind === "BALANCE" ? 0 : 1;
    if (!/^\d+$/.test(raw) || points < min || points > MAX_POINTS) {
      addError = `Enter whole points from ${min} to ${pts(MAX_POINTS)}.`;
      return;
    }
    const occurredAtEpochMs: number | null = occurredAtFor(String(dateText ?? ""));
    if (occurredAtEpochMs === null || occurredAtEpochMs > Date.now()) {
      addError = "Pick a date that is today or earlier.";
      return;
    }
    addError = null;
    isAdding = true;
    try {
      const ok: boolean = await ledger.addRewardEntry({
        accountId: account.id,
        kind,
        points,
        occurredAtEpochMs,
        note: noteText.trim() === "" ? null : noteText.trim(),
      });
      if (ok) {
        pointsText = "";
        noteText = "";
      }
    } finally {
      isAdding = false;
    }
  }

  // --- delete with confirm ---
  let confirmingId = $state<string | null>(null);
  let deletingId = $state<string | null>(null);

  async function onDelete(id: string): Promise<void> {
    deletingId = id;
    try {
      await ledger.deleteRewardEntry(id);
    } finally {
      deletingId = null;
      confirmingId = null;
    }
  }
</script>

<section class="section-block" aria-labelledby="rewards-heading">
  <h2 id="rewards-heading" class="section-title">Rewards · {period.label}</h2>
  <div class="panel summary">
    <p class="rate tabular">
      {#if summary.returnRateBps === null}
        No eligible spend yet.
      {:else}
        <strong>{formatRatePct(summary.returnRateBps)}% back (estimate)</strong>
        · {formatInrMajor(summary.cashbackMinor)} cashback + {formatInrMajor(
          summary.earnedValueMinor ?? 0
        )} in points on {formatInrMajor(summary.eligibleSpendMinor)} spend
      {/if}
    </p>
    {#if summary.pointsBalance === null}
      <p class="line">No points recorded yet.</p>
    {:else}
      <p class="line tabular">
        Earned {pts(summary.pointsEarned)} · redeemed {pts(summary.pointsRedeemed)} · expired {pts(
          summary.pointsExpired
        )}
      </p>
      <p class="line tabular">
        {#if summary.balanceValueMinor !== null}
          Balance {pts(summary.pointsBalance)} points ≈ {formatInrMajor(summary.balanceValueMinor)}
        {:else}
          Balance {pts(summary.pointsBalance)} points · value per point not set
        {/if}
      </p>
    {/if}
    {#if summary.pointsEarned > 0 && !hasValue}
      <p class="line note">Points are left out of the rate until you set a value per point.</p>
    {/if}
    {#if lastStatement !== null && lastCost !== null}
      <h3 class="statement-title">
        Last statement · {formatDateOnly(lastStatement.periodStartEpochMs)} – {formatDateOnly(
          lastStatement.periodEndEpochMs
        )}
      </h3>
      <p class="line tabular">
        Cost of the card {moneyOrNotShown(lastCost.costMinor)} · interest {moneyOrNotShown(
          lastStatement.interestMinor
        )} · fees {moneyOrNotShown(lastStatement.feesMinor)} · GST {moneyOrNotShown(lastStatement.gstMinor)}
      </p>
      <p class="line tabular">
        Back from the card {moneyOrNotShown(lastCost.rewardsMinor)} · cashback {moneyOrNotShown(
          lastStatement.cashbackMinor
        )} ·
        {#if lastStatement.pointsEarned === null}
          points Not shown
        {:else if lastCost.hasUnvaluedPoints}
          {pts(lastStatement.pointsEarned)} {lastStatement.pointsLabel ?? "points"} earned, value per point not set
        {:else}
          {pts(lastStatement.pointsEarned)} {lastStatement.pointsLabel ?? "points"} earned ≈ {formatInrMajor(
            pointsValueMinor(lastStatement.pointsEarned, account.pointValueMilliRupees ?? 0)
          )}
        {/if}
      </p>
      <p class="line note">
        From the imported statement. Not shown means Ftracker did not find that figure on it (some fee lines are not
        read yet), so the cost may be higher.
      </p>
    {/if}
  </div>

  <div class="forms responsive-grid responsive-grid--insights">
    <form class="panel form" onsubmit={(event) => void onSaveValue(event)} novalidate>
      <h3 class="form-title">Set point value</h3>
      <label class="field">
        <span>Rupees per point (blank clears)</span>
        <input
          type="text"
          inputmode="decimal"
          placeholder="0.25"
          bind:value={valueText}
          aria-invalid={valueError !== null}
          aria-describedby={valueError !== null ? "reward-value-error" : undefined}
        />
      </label>
      {#if valueError !== null}
        <p id="reward-value-error" class="error" role="alert">{valueError}</p>
      {/if}
      <button type="submit" class="btn btn-secondary" disabled={isSavingValue}>
        {isSavingValue ? "Saving…" : "Set point value"}
      </button>
    </form>

    <form class="panel form" onsubmit={(event) => void onAdd(event)} novalidate>
      <h3 class="form-title">Add points</h3>
      <label class="field">
        <span>Kind</span>
        <select bind:value={kind}>
          {#each Object.entries(KIND_LABELS) as [value, label] (value)}
            <option {value}>{label}</option>
          {/each}
        </select>
      </label>
      <label class="field">
        <span>Points</span>
        <input
          type="text"
          inputmode="numeric"
          bind:value={pointsText}
          aria-invalid={addError !== null}
          aria-describedby={addError !== null ? "reward-add-error" : undefined}
        />
      </label>
      <label class="field">
        <span>Date</span>
        <input type="date" bind:value={dateText} max={istDateIso(nowMs)} />
      </label>
      <label class="field">
        <span>Note (optional)</span>
        <input type="text" bind:value={noteText} maxlength="200" />
      </label>
      {#if addError !== null}
        <p id="reward-add-error" class="error" role="alert">{addError}</p>
      {/if}
      <button type="submit" class="btn btn-primary" disabled={isAdding}>
        {isAdding ? "Adding…" : "Add points"}
      </button>
    </form>
  </div>

  {#if entries.length > 0}
    <table class="data-table entries">
      <caption class="sr-only">Points entries for this card</caption>
      <thead>
        <tr>
          <th scope="col">Date</th>
          <th scope="col">Kind</th>
          <th scope="col" class="num">Points</th>
          <th scope="col">Note</th>
          <th scope="col"><span class="sr-only">Actions</span></th>
        </tr>
      </thead>
      <tbody>
        {#each entries as entry (entry.id)}
          <tr>
            <td>{formatDateOnly(entry.occurredAtEpochMs)}</td>
            <td>{kindLabel(entry.kind)}</td>
            <td class="num tabular">{pts(entry.points)}</td>
            <td>{entry.note ?? ""}</td>
            <td class="actions">
              {#if confirmingId === entry.id}
                <button
                  type="button"
                  class="btn btn-danger"
                  disabled={deletingId === entry.id}
                  onclick={() => void onDelete(entry.id)}
                >
                  {deletingId === entry.id ? "Deleting…" : "Confirm delete"}
                </button>
                <button type="button" class="btn btn-ghost" onclick={() => (confirmingId = null)}>
                  Cancel
                </button>
              {:else}
                <button
                  type="button"
                  class="btn btn-ghost"
                  aria-label={`Delete ${kindLabel(entry.kind)} ${pts(entry.points)} points on ${formatDateOnly(entry.occurredAtEpochMs)}`}
                  onclick={() => (confirmingId = entry.id)}
                >
                  Delete
                </button>
              {/if}
            </td>
          </tr>
        {/each}
      </tbody>
    </table>
  {/if}
</section>

<style>
  .summary p {
    margin: 0;
  }

  .summary {
    display: grid;
    gap: calc(var(--space) * 0.75);
    margin-bottom: calc(var(--space) * 1.5);
  }

  .line {
    color: var(--c-text-secondary);
    font-size: 0.9rem;
  }

  .forms {
    margin-bottom: calc(var(--space) * 1.5);
  }

  .form {
    display: grid;
    gap: calc(var(--space) * 1.25);
    align-content: start;
  }

  .statement-title {
    margin: calc(var(--space) * 0.5) 0 0;
    font-size: 0.9rem;
    font-weight: 600;
    color: var(--c-text-primary);
  }

  .form-title {
    margin: 0;
    font-size: 0.9rem;
    font-weight: 600;
  }

  .form .btn {
    justify-self: start;
  }

  .error {
    margin: 0;
    color: var(--c-status-overdue);
    font-size: 0.85rem;
  }

  .entries .num {
    text-align: right;
  }

  .entries .actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space);
    justify-content: flex-end;
  }
</style>
