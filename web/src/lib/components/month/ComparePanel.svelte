<script lang="ts">
  import {
    effectiveSpendChoice,
    nextIdsAfterToggle,
    ofIds,
    scopeIds,
    withScope,
    type ComparisonChoice,
    type PeriodChoice,
    type ScopeChoice,
    type SpendChoice,
  } from "../../analytics/spendChoice";
  import { statementDayOf } from "../../analytics/cardCycles";
  import { istDateIso } from "../../analytics/spendComparison";
  import type { SyncAccount, SyncStatement } from "../../api/types";
  import Button from "../ds/Button.svelte";
  import Chip from "../ds/Chip.svelte";
  import Field from "../ds/Field.svelte";
  import SidePanel from "../ds/SidePanel.svelte";
  import Switch from "../ds/Switch.svelte";

  type Props = {
    choice: SpendChoice;
    accounts: readonly SyncAccount[];
    statements: readonly SyncStatement[];
    nowMs: number;
    /** `periodPicked` tells the screen to drop a month opened by route. */
    onchange: (next: SpendChoice, periodPicked: boolean) => void;
    onclose: () => void;
  };

  let { choice, accounts, statements, nowMs, onchange, onclose }: Props = $props();

  const eff = $derived(effectiveSpendChoice(choice, accounts, statements));
  const active = $derived(eff.choice);
  const picked: readonly string[] = $derived(scopeIds(active.scope));

  const periods: readonly { kind: PeriodChoice["kind"]; label: string }[] = $derived([
    ...(eff.statementDay === null
      ? []
      : [
          { kind: "this_cycle" as const, label: "This cycle" },
          { kind: "last_cycle" as const, label: "Last cycle" },
        ]),
    { kind: "this_month", label: "This month" },
    { kind: "last_month", label: "Last month" },
    { kind: "last_30", label: "Last 30 days" },
    { kind: "custom", label: "Custom range" },
  ]);
  const comparisons: readonly { kind: ComparisonChoice["kind"]; label: string }[] = [
    { kind: "previous", label: "Previous period" },
    { kind: "last_year", label: "Same period last year" },
    { kind: "average_3", label: "Average of last 3" },
    { kind: "custom", label: "Custom range" },
  ];

  function dayOf(id: string): number | null {
    const account: SyncAccount | undefined = accounts.find((a) => a.id === id);
    return account === undefined ? null : statementDayOf(account, statements);
  }

  function toggleAccount(id: string): void {
    const next: ScopeChoice = ofIds(nextIdsAfterToggle(picked, id, !picked.includes(id)));
    if (ofIds(picked).kind === next.kind && next.kind === "account" && picked.includes(next.accountId)) return;
    onchange(withScope(active, next, next.kind === "account" ? dayOf(next.accountId) : null), true);
  }

  function setPeriod(kind: PeriodChoice["kind"]): void {
    const today: string = istDateIso(nowMs);
    const period: PeriodChoice =
      kind === "custom" ? (active.period.kind === "custom" ? active.period : { kind, start: today, end: today }) : { kind };
    onchange({ ...active, period }, true);
  }

  function setComparison(kind: ComparisonChoice["kind"]): void {
    const today: string = istDateIso(nowMs);
    const comparison: ComparisonChoice =
      kind === "custom"
        ? active.comparison.kind === "custom"
          ? active.comparison
          : { kind, start: today, end: today }
        : { kind };
    onchange({ ...active, comparison }, false);
  }

  function setRange(which: "period" | "comparison", field: "start" | "end", value: string): void {
    const current: PeriodChoice | ComparisonChoice = which === "period" ? active.period : active.comparison;
    if (current.kind !== "custom" || value === "") return;
    const next = { ...current, [field]: value };
    // Keep the range valid: move the other end to the picked day.
    if (next.end < next.start) next[field === "start" ? "end" : "start"] = value;
    onchange({ ...active, [which]: next }, which === "period");
  }
</script>

{#snippet range(which: "period" | "comparison", start: string, end: string)}
  <div class="range">
    <Field id={`${which}-from`} label="From" type="date" bind:value={() => start, (value: string) => setRange(which, "start", value)} />
    <Field id={`${which}-to`} label="To" type="date" bind:value={() => end, (value: string) => setRange(which, "end", value)} />
  </div>
{/snippet}

<SidePanel open title="Compare" {onclose}>
  <div class="body">
    <section class="group" aria-labelledby="accounts-label">
      <h3 id="accounts-label">Accounts</h3>
      <div class="chips">
        <Chip selected={active.scope.kind === "combined"} onclick={() => onchange(withScope(active, { kind: "combined" }, null), true)}>
          All, with cash
        </Chip>
        {#each accounts.filter((a) => a.isApproved && !a.isArchived) as account (account.id)}
          <Chip selected={picked.includes(account.id)} onclick={() => toggleAccount(account.id)}>{account.displayName}</Chip>
        {/each}
      </div>
    </section>

    <section class="group" aria-labelledby="period-label">
      <h3 id="period-label">Period</h3>
      <div class="chips">
        {#each periods as option (option.kind)}
          <Chip selected={active.period.kind === option.kind} onclick={() => setPeriod(option.kind)}>{option.label}</Chip>
        {/each}
      </div>
      {#if active.period.kind === "custom"}
        {@render range("period", active.period.start, active.period.end)}
      {/if}
    </section>

    <section class="group" aria-labelledby="compare-with-label">
      <h3 id="compare-with-label">Compare with</h3>
      <div class="chips">
        {#each comparisons as option (option.kind)}
          <Chip selected={active.comparison.kind === option.kind} onclick={() => setComparison(option.kind)}>{option.label}</Chip>
        {/each}
      </div>
      {#if active.comparison.kind === "custom"}
        {@render range("comparison", active.comparison.start, active.comparison.end)}
      {/if}
    </section>

    <div class="switches">
      <Switch checked={active.sameDayToDate} label="Same days so far" labelVisible onchange={(value: boolean) => onchange({ ...active, sameDayToDate: value }, false)} />
      <p class="hint">While a period is still open, compare only as many days as it has had.</p>
      <Switch checked={active.hideInvestments} label="Hide investments from spend" labelVisible onchange={(value: boolean) => onchange({ ...active, hideInvestments: value }, false)} />
    </div>
  </div>

  {#snippet footer()}
    <Button variant="primary" size="l" onclick={onclose}>Done</Button>
  {/snippet}
</SidePanel>

<style>
  .body {
    display: grid;
    gap: var(--space-24);
    align-content: start;
  }

  .group,
  .switches {
    display: grid;
    gap: var(--space-12);
  }

  .group h3,
  .hint {
    margin: 0;
  }

  .group h3 {
    font: var(--v3-type-title-m);
  }

  .hint {
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
  }

  .chips {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-8);
  }

  .range {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: var(--space-12);
  }
</style>
