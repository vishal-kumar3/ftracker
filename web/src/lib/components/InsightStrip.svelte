<script lang="ts">
  import {
    comparisonLabel,
    effectiveSpendChoice,
    periodLabel,
    resolveSpendChoice,
    scopeRows,
    type SpendChoice,
  } from "../analytics/spendChoice";
  import { applyMoneyKinds, computeBridge } from "../analytics/spendBridge";
  import { OWN_TRANSFER, USER_KINDS, istDayStartMs } from "../analytics/aggregates";
  import { pickInsights, type Insight } from "../analytics/insightStrip";
  import { compareSpend, comparisonHeadlineLabel, merchantKey } from "../analytics/spendComparison";
  import { formatDateOnly, formatInrMajor } from "../format/money";
  import type { SyncAccount, SyncStatement, SyncTransaction } from "../api/types";

  type Props = {
    rows: readonly SyncTransaction[];
    accounts: readonly SyncAccount[];
    statements: readonly SyncStatement[];
    choice: SpendChoice;
    nowMs: number;
    onSetTags: (id: string, note: string | null, tags: string[]) => void;
  };

  let { rows, accounts, statements, choice, nowMs, onSetTags }: Props = $props();

  const eff = $derived(effectiveSpendChoice(choice, accounts, statements));
  const active = $derived(eff.choice);
  const resolved = $derived(resolveSpendChoice(active, nowMs, eff.statementDay));
  const scoped = $derived(scopeRows(rows, active.scope));
  const label = $derived(periodLabel(resolved.period, nowMs, eff.account?.displayName ?? null));
  const result = $derived(
    compareSpend(scoped, resolved.period, resolved.basis, nowMs, active.sameDayToDate, active.hideInvestments)
  );
  const bridge = $derived(
    computeBridge(scoped, isoStart(resolved.period.startDate), isoStart(resolved.period.endDateExclusive), active.hideInvestments)
  );
  const insights = $derived(pickInsights(scoped, resolved.period, result, bridge, nowMs, active.hideInvestments));
  const against = $derived(
    comparisonHeadlineLabel(resolved.basis, result.comparisonDays, comparisonLabel(resolved.basis, nowMs))
  );

  function isoStart(iso: string): number {
    const [y, m, d] = iso.split("-").map(Number);
    return istDayStartMs(y, m - 1, d);
  }

  function merchant(key: string | null): string {
    return key === null || key === merchantKey(null)
      ? "Unknown merchant"
      : key.split(" ").map((w) => w.charAt(0).toUpperCase() + w.slice(1)).join(" ");
  }

  function cadence(days: number): string {
    return days === 7 ? "every week" : days === 30 ? "every month" : days === 91 ? "about every 3 months" : "every year";
  }

  function title(i: Insight): string {
    switch (i.kind) {
      case "change":
        return i.amountMinor > 0
          ? `${formatInrMajor(i.amountMinor)} more than ${against}`
          : `${formatInrMajor(-i.amountMinor)} less than ${against}`;
      case "one_off":
        return i.count === 1 ? "One big payment kept out of your everyday spend" : `${i.count} big payments kept out of your everyday spend`;
      case "new_habit":
        return `New this period: ${merchant(i.merchantKey)}`;
      default:
        return `${merchant(i.merchantKey)} comes ${cadence(i.cadenceDays)}`;
    }
  }

  function detail(i: Insight): string {
    switch (i.kind) {
      case "change": {
        if (i.merchantKey === null) return "No single merchant explains it.";
        const without: number = i.amountMinor - i.causeMinor;
        const rest: string = without === 0 ? "Nothing else changed." : `Without it, ${formatInrMajor(Math.abs(without))} ${without > 0 ? "more" : "less"}.`;
        return `Mostly ${merchant(i.merchantKey)}, ${formatInrMajor(Math.abs(i.causeMinor))}. ${rest}`;
      }
      case "one_off":
        return `${formatInrMajor(i.amountMinor)} in total, largest to ${merchant(i.merchantKey)} on ${formatDateOnly(i.dateMs)}. Tap if this repeats.`;
      case "new_habit":
        return `${i.count} payments, ${formatInrMajor(i.amountMinor)}, and none in ${against}.`;
      default:
        return `About ${formatInrMajor(i.amountMinor)}, next around ${formatDateOnly(i.dateMs)}. Seen ${i.count} times.`;
    }
  }

  function rowsOf(i: Insight): SyncTransaction[] {
    const ids = new Set(i.rowIds);
    return rows.filter((r) => ids.has(r.id)).sort((a, b) => b.occurredAtEpochMs - a.occurredAtEpochMs);
  }

  // One-off rows can be un-flagged ("Not a one-off"); any other row can be marked as a move between own accounts.
  function correct(i: Insight, row: SyncTransaction): void {
    const tags: string[] = row.tags ?? [];
    if (i.kind === "one_off") {
      const keep = new Set(USER_KINDS.filter((k) => tags.includes(k) && k !== "one_off"));
      onSetTags(row.id, row.note ?? null, applyMoneyKinds(tags, keep, true));
    } else {
      const keep = new Set(USER_KINDS.filter((k) => tags.includes(k)));
      keep.add(OWN_TRANSFER);
      onSetTags(row.id, row.note ?? null, applyMoneyKinds(tags, keep, false));
    }
  }
</script>

{#if insights.length > 0}
  <section class="panel card" aria-label="What changed">
    <h2 class="headline">What changed</h2>
    <p class="sub">{label}. Select an insight to see its transactions.</p>
    <ul class="insights">
      {#each insights as insight (insight.kind + (insight.merchantKey ?? ""))}
        <li>
          <details>
            <summary>
              <span class="title">{title(insight)}</span>
              <span class="detail">{detail(insight)}</span>
            </summary>
            <ul class="rows">
              {#each rowsOf(insight) as row (row.id)}
                <li>
                  <span>{formatDateOnly(row.occurredAtEpochMs)} · {row.merchantName ?? "Unknown merchant"}</span>
                  <span class="tabular">{formatInrMajor(row.amountMinor)}</span>
                  <button type="button" class="link" onclick={() => correct(insight, row)}>
                    {insight.kind === "one_off" ? "Not a one-off" : "This is a transfer"}
                  </button>
                </li>
              {/each}
            </ul>
          </details>
        </li>
      {/each}
    </ul>
    <p class="honest">Counts reviewed spends only.</p>
  </section>
{/if}

<style>
  .card { margin-bottom: calc(var(--space) * 3); }
  .headline { margin: 0; font-size: 1.25rem; font-weight: 600; }
  .sub, .honest { margin: calc(var(--space) * 0.5) 0 0; color: var(--c-text-secondary); font-size: 0.9rem; }
  .insights, .rows { list-style: none; margin: var(--space) 0 0; padding: 0; }
  .insights > li { border-bottom: 1px solid var(--c-border-subtle); }
  summary { display: grid; gap: calc(var(--space) * 0.25); padding: calc(var(--space) * 0.75) 0; cursor: pointer; min-height: 44px; }
  .title { font-weight: 600; }
  .detail { color: var(--c-text-secondary); font-size: 0.9rem; }
  .rows li { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--space); padding: calc(var(--space) * 0.5) 0; }
  .link { background: none; border: 0; color: var(--c-accent, inherit); text-decoration: underline; cursor: pointer; font: inherit; min-height: 44px; }
</style>
