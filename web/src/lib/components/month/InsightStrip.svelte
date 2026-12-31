<script lang="ts">
  import {
    comparisonLabel,
    effectiveSpendChoice,
    periodLabel,
    resolveSpendChoice,
    scopeLabel,
    scopeRows,
    type SpendChoice,
  } from "../../analytics/spendChoice";
  import { computeBridge } from "../../analytics/spendBridge";
  import { INVESTMENT, NOT_RECURRING, ONE_OFF, OWN_TRANSFER, SPLIT_PAYBACK, istDayStartMs } from "../../analytics/aggregates";
  import { notRecurringTarget, pickInsights, type Insight } from "../../analytics/insightStrip";
  import { compareSpend, comparisonHeadlineLabel, daysBetween, merchantKey, type SpendPeriod } from "../../analytics/spendComparison";
  import { formatDateOnly, formatInrMajor } from "../../format/money";
  import type { SyncAccount, SyncStatement, SyncTransaction } from "../../api/types";
  import { catalogOptions, labelCategory, type CatalogRow } from "../../categories";
  import CategoryPicker from "../CategoryPicker.svelte";
  import { hrefFor } from "../../router";

  type Props = {
    periodOverride?: SpendPeriod;
    rows: readonly SyncTransaction[];
    accounts: readonly SyncAccount[];
    statements: readonly SyncStatement[];
    budgets: readonly { categoryId: string; amountMinor: number }[];
    catalog: readonly CatalogRow[];
    choice: SpendChoice;
    nowMs: number;
    onSetTags: (id: string, note: string | null, tags: string[]) => void;
    onSetCategory: (id: string, categoryId: string | null) => void;
  };

  let { rows, accounts, statements, budgets, catalog, choice, nowMs, onSetTags, onSetCategory, periodOverride }: Props = $props();

  const eff = $derived(effectiveSpendChoice(choice, accounts, statements));
  const active = $derived(eff.choice);
  const resolved = $derived(resolveSpendChoice(active, nowMs, eff.statementDay, periodOverride));
  const scoped = $derived(scopeRows(rows, active.scope));
  const label = $derived(periodLabel(resolved.period, nowMs, scopeLabel(active.scope, eff.account?.displayName ?? null)));
  const result = $derived(
    compareSpend(scoped, resolved.period, resolved.basis, nowMs, active.sameDayToDate, active.hideInvestments)
  );
  const bridge = $derived(
    computeBridge(scoped, isoStart(resolved.period.startDate), isoStart(resolved.period.endDateExclusive), active.hideInvestments)
  );
  const insights = $derived(
    pickInsights(scoped, resolved.period, result, bridge, nowMs, active.hideInvestments, {
      budgets,
      statements,
      accounts,
      scopeAccountId: active.scope.kind === "account" ? active.scope.accountId : null,
      scopeAccountIds: active.scope.kind === "selected" ? active.scope.accountIds : null,
      comparisonPeriods: resolved.basis.kind === "single" ? [resolved.basis.period] : resolved.basis.periods,
    })
  );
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
      case "budget_pace": {
        const name: string = labelCategory(i.subjectId ?? "", catalog);
        const cap: number = i.capMinor ?? 0;
        return i.amountMinor > cap ? `${name}: ${formatInrMajor(i.amountMinor - cap)} over budget` : `${name} is ahead of pace`;
      }
      case "card_due": {
        const card: string = accounts.find((a) => a.id === i.subjectId)?.displayName ?? "Card";
        const due: string = formatDateOnly(i.dateMs);
        return i.isOverdue
          ? `${card} bill ${formatInrMajor(i.amountMinor)} · overdue, was due ${due}`
          : `${card} bill ${formatInrMajor(i.amountMinor)} · due ${due}`;
      }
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
      case "budget_pace": {
        const parts: string[] = [
          `${formatInrMajor(i.amountMinor)} of ${formatInrMajor(i.capMinor ?? 0)} so far. Pace for today is ${formatInrMajor(i.causeMinor)}.`,
        ];
        if (resolved.period.kind !== "month") {
          const days: number = daysBetween(resolved.period.startDate, resolved.period.endDateExclusive);
          parts.push(days === 1 ? "Budget prorated for 1 day." : `Budget prorated for ${days} days.`);
        }
        const more: number = i.count - 1;
        if (more > 0) parts.push(more === 1 ? "1 more category is ahead of pace." : `${more} more categories are ahead of pace.`);
        return parts.join(" ");
      }
      case "card_due": {
        const more: number = i.count - 1;
        const tail: string =
          more <= 0 ? "" : more === 1 ? " 1 more card bill needs attention." : ` ${more} more card bills need attention.`;
        return `Ftracker does not pay banks. Pay in your bank app, then mark it paid on the card.${tail}`;
      }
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

  // "Not recurring": tag the newest row that has room; the strip skips any merchant with that tag. Undo is the store's toast.
  function dismissRecurring(i: Insight): void {
    const target = notRecurringTarget(rowsOf(i));
    if (target) onSetTags(target.id, target.note ?? null, [...(target.tags ?? []), NOT_RECURRING]);
  }

  function correctionKinds(row: SyncTransaction): readonly string[] {
    return row.type === "CREDIT"
      ? [SPLIT_PAYBACK]
      : [OWN_TRANSFER, INVESTMENT, ONE_OFF];
  }

  function correctionLabel(kind: string): string {
    if (kind === OWN_TRANSFER) return "Own transfer";
    if (kind === INVESTMENT) return "Investment";
    if (kind === SPLIT_PAYBACK) return "Split payback";
    return "One-off";
  }

  function toggleCorrection(row: SyncTransaction, kind: string, checked: boolean): void {
    const next: Set<string> = new Set(row.tags ?? []);
    if (checked) next.add(kind);
    else next.delete(kind);
    onSetTags(row.id, row.note ?? null, [...next]);
  }
</script>

{#if insights.length > 0}
  <section class="card" aria-label="Worth a look">
    <h3 class="headline">Worth a look</h3>
    <p class="sub">{label}. Select an insight to see its transactions and correct them.</p>
    <ul class="insights">
      {#each insights as insight (insight.kind + (insight.merchantKey ?? ""))}
        <li>
          {#if insight.kind === "card_due" && insight.subjectId}
            <a class="due" href={hrefFor({ name: "card", accountId: insight.subjectId })}>
              <span class="title">{title(insight)}</span>
              <span class="detail">{detail(insight)}</span>
              <span class="open">Open card ›</span>
            </a>
          {:else}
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
                  <CategoryPicker
                    value={row.categoryId}
                    options={catalogOptions(catalog)}
                    onChange={(categoryId) => onSetCategory(row.id, categoryId)}
                  />
                  <fieldset class="corrections">
                    <legend>Correction</legend>
                    {#each correctionKinds(row) as kind (kind)}
                      <label>
                        <input
                          type="checkbox"
                          checked={(row.tags ?? []).includes(kind)}
                          onchange={(event) => toggleCorrection(row, kind, event.currentTarget.checked)}
                        />
                        {correctionLabel(kind)}
                      </label>
                    {/each}
                  </fieldset>
                </li>
              {/each}
            </ul>
            {#if insight.kind === "recurring" && notRecurringTarget(rowsOf(insight))}
              <button type="button" class="link" onclick={() => dismissRecurring(insight)}>Not recurring</button>
            {/if}
          </details>
          {/if}
        </li>
      {/each}
    </ul>
    <p class="honest">Counts reviewed spends only.</p>
  </section>
{/if}

<style>
  .card { display: grid; gap: var(--space-8); padding: var(--space-16) var(--space-20); border: 1px solid var(--v3-line-soft); border-radius: var(--radius-lg); background: var(--v3-surface-1); }
  .headline { margin: 0; font: var(--v3-type-title-m); }
  .sub, .honest, .detail { margin: 0; color: var(--v3-text-2); font: var(--v3-type-body-s); }
  .insights, .rows { list-style: none; margin: 0; padding: 0; }
  .insights > li { border-bottom: 1px solid var(--v3-line-soft); }
  summary, .due { display: grid; gap: var(--space-4); padding: var(--space-12) 0; cursor: pointer; min-height: var(--space-48); }
  .due { color: inherit; text-decoration: none; }
  .open { text-decoration: underline; font: var(--v3-type-label-m); }
  .title { font: var(--v3-type-label-l); }
  .rows li { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--space-8); padding: var(--space-8) 0; }
  .corrections { flex-basis: 100%; border: 0; margin: 0; padding: 0; display: grid; gap: var(--space-4); }
  .corrections label { min-height: var(--space-48); display: flex; align-items: center; gap: var(--space-8); }
  .link { background: none; border: 0; color: inherit; text-decoration: underline; cursor: pointer; font: inherit; min-height: var(--space-48); }
</style>
