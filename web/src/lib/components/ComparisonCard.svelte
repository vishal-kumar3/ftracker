<script lang="ts">
  import {
    comparisonLabel,
    isPeriodOpen,
    periodLabel,
    resolveSpendChoice,
    type ComparisonChoice,
    type PeriodChoice,
    type SpendChoice,
  } from "../analytics/spendChoice";
  import { compareSpend, dayCount, merchantKey, type CauseDelta } from "../analytics/spendComparison";
  import { labelCategory } from "../categories";
  import { formatInrMajor, formatInrWhole } from "../format/money";
  import type { SyncTransaction } from "../api/types";
  import type { CatalogRow } from "../categories";

  type Props = {
    rows: readonly SyncTransaction[];
    choice: SpendChoice;
    catalog: readonly CatalogRow[];
    nowMs: number;
    onChange: (next: SpendChoice) => void;
  };

  let { rows, choice, catalog, nowMs, onChange }: Props = $props();

  const resolved = $derived(resolveSpendChoice(choice, nowMs));
  const result = $derived(
    compareSpend(rows, resolved.period, resolved.basis, nowMs, choice.sameDayToDate)
  );
  const currentLabel = $derived(periodLabel(resolved.period, nowMs));
  const againstLabel = $derived(comparisonLabel(resolved.basis, nowMs));
  const isOpen = $derived(isPeriodOpen(resolved.period, nowMs));
  const hasCauses = $derived(
    result.topCategoryCauses.length > 0 || result.topMerchantCauses.length > 0
  );

  // Only some days of a calendar/custom comparison were counted: say so instead of naming the whole period.
  const headlineAgainst = $derived(
    resolved.basis.kind === "single" &&
      resolved.basis.period.kind !== "rolling" &&
      result.comparisonDays < dayCount(resolved.basis.period)
      ? `the same days of ${againstLabel}`
      : againstLabel
  );
  const headline = $derived(
    result.deltaMinor > 0
      ? `${formatInrMajor(result.deltaMinor)} more than ${headlineAgainst}`
      : result.deltaMinor < 0
        ? `${formatInrMajor(-result.deltaMinor)} less than ${headlineAgainst}`
        : `Same as ${headlineAgainst}`
  );

  function signed(minor: number): string {
    return `${minor > 0 ? "+" : "−"}${formatInrMajor(Math.abs(minor))}`;
  }

  function days(n: number): string {
    return n === 1 ? "1 day" : `${n} days`;
  }

  function merchantLabel(key: string): string {
    return key === merchantKey(null)
      ? "Unknown merchant"
      : key.split(" ").map((w) => w.charAt(0).toUpperCase() + w.slice(1)).join(" ");
  }

  function categoryCause(c: CauseDelta<string | null>): string {
    return labelCategory(c.key, catalog);
  }

  function setPeriod(value: string): void {
    const kind = value as PeriodChoice["kind"];
    const today: string = new Date(nowMs + 330 * 60_000).toISOString().slice(0, 10);
    const keepCustom = choice.period.kind === "custom" ? choice.period : null;
    onChange({
      ...choice,
      period: kind === "custom" ? (keepCustom ?? { kind: "custom", start: today, end: today }) : { kind },
    });
  }

  function setComparison(value: string): void {
    const kind = value as ComparisonChoice["kind"];
    const today: string = new Date(nowMs + 330 * 60_000).toISOString().slice(0, 10);
    const keepCustom = choice.comparison.kind === "custom" ? choice.comparison : null;
    onChange({
      ...choice,
      comparison:
        kind === "custom" ? (keepCustom ?? { kind: "custom", start: today, end: today }) : { kind },
    });
  }

  function setRange(which: "period" | "comparison", field: "start" | "end", value: string): void {
    const current = which === "period" ? choice.period : choice.comparison;
    if (current.kind !== "custom" || value === "") {
      return;
    }
    const next = { ...current, [field]: value };
    if (next.end < next.start) {
      // Keep the range valid: move the other end to the picked day.
      next[field === "start" ? "end" : "start"] = value;
    }
    onChange({ ...choice, [which]: next });
  }
</script>

<section class="panel card" aria-label="Spending comparison">
  <h2 class="headline">{headline}</h2>
  <p class="sub">{currentLabel} compared with {againstLabel}</p>
  {#if result.showPerDay}
    <p class="sub tabular">
      {days(result.currentDays)} vs {days(result.comparisonDays)} ·
      {formatInrWhole(result.currentPerDayMinor)}/day vs {formatInrWhole(result.comparisonPerDayMinor)}/day
    </p>
  {/if}

  {#if hasCauses}
    {#if result.topCategoryCauses.length > 0}
      <h3 class="eyebrow">By category (before refunds and cashback)</h3>
      <ul>
        {#each result.topCategoryCauses as cause (cause.key ?? "uncategorized")}
          <li><span>{categoryCause(cause)}</span><span class="tabular">{signed(cause.deltaMinor)}</span></li>
        {/each}
      </ul>
    {/if}
    {#if result.topMerchantCauses.length > 0}
      <h3 class="eyebrow">By merchant (after refunds and cashback)</h3>
      <ul>
        {#each result.topMerchantCauses as cause (cause.key)}
          <li><span>{merchantLabel(cause.key)}</span><span class="tabular">{signed(cause.deltaMinor)}</span></li>
        {/each}
      </ul>
    {/if}
  {:else}
    <p class="sub">No single cause stands out.</p>
  {/if}

  <div class="pickers">
    <label class="field">
      Period
      <select class="control" value={choice.period.kind} onchange={(e) => setPeriod(e.currentTarget.value)}>
        <option value="this_month">This month</option>
        <option value="last_month">Last month</option>
        <option value="last_30">Last 30 days</option>
        <option value="custom">Custom range</option>
      </select>
    </label>
    {#if choice.period.kind === "custom"}
      <label class="field">
        From
        <input class="control" type="date" value={choice.period.start}
          onchange={(e) => setRange("period", "start", e.currentTarget.value)} />
      </label>
      <label class="field">
        To
        <input class="control" type="date" value={choice.period.end}
          onchange={(e) => setRange("period", "end", e.currentTarget.value)} />
      </label>
    {/if}
    <label class="field">
      Compare with
      <select class="control" value={choice.comparison.kind} onchange={(e) => setComparison(e.currentTarget.value)}>
        <option value="previous">Previous period</option>
        <option value="last_year">Same period last year</option>
        <option value="average_3">Average of last 3</option>
        <option value="custom">Custom range</option>
      </select>
    </label>
    {#if choice.comparison.kind === "custom"}
      <label class="field">
        From
        <input class="control" type="date" value={choice.comparison.start}
          onchange={(e) => setRange("comparison", "start", e.currentTarget.value)} />
      </label>
      <label class="field">
        To
        <input class="control" type="date" value={choice.comparison.end}
          onchange={(e) => setRange("comparison", "end", e.currentTarget.value)} />
      </label>
    {/if}
    {#if isOpen}
      <label class="field">
        Days compared
        <select
          class="control"
          value={choice.sameDayToDate ? "same" : "full"}
          onchange={(e) => onChange({ ...choice, sameDayToDate: e.currentTarget.value === "same" })}
        >
          <option value="same">Same days so far</option>
          <option value="full">Full period</option>
        </select>
      </label>
    {/if}
  </div>
  <p class="honest">Counts reviewed spends only</p>
</section>

<style>
  .card {
    margin-bottom: calc(var(--space) * 3);
  }

  .headline {
    margin: 0;
    font-size: 1.25rem;
    font-weight: 600;
  }

  .sub,
  .honest {
    margin: calc(var(--space) * 0.5) 0 0;
    color: var(--c-text-secondary);
    font-size: 0.9rem;
  }

  .eyebrow {
    margin: calc(var(--space) * 1.5) 0 0;
    color: var(--c-text-secondary);
    font-size: 0.75rem;
    font-weight: 600;
    letter-spacing: 0.04em;
    text-transform: uppercase;
  }

  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }

  li {
    display: flex;
    justify-content: space-between;
    gap: var(--space);
    padding: calc(var(--space) * 0.75) 0;
    border-bottom: 1px solid var(--c-border-subtle);
  }

  li:last-child {
    border-bottom: none;
  }

  .pickers {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space);
    margin-top: calc(var(--space) * 2);
  }
</style>
