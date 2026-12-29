<script lang="ts">
  import {
    comparisonLabel,
    effectiveSpendChoice,
    isPeriodOpen,
    nextIdsAfterToggle,
    ofIds,
    periodLabel,
    resolveSpendChoice,
    scopeIds,
    scopeLabel,
    scopeRows,
    withScope,
    type ComparisonChoice,
    type PeriodChoice,
    type ScopeChoice,
    type SpendChoice,
  } from "../analytics/spendChoice";
  import { cardCycleRows, cardsWithoutStatementDay, statementDayOf } from "../analytics/cardCycles";
  import { compareSpend, comparisonHeadlineLabel, merchantKey, type CauseDelta } from "../analytics/spendComparison";
  import { labelCategory } from "../categories";
  import { formatDateOnly, formatInrMajor, formatInrWhole } from "../format/money";
  import type { SyncAccount, SyncStatement, SyncTransaction } from "../api/types";
  import type { CatalogRow } from "../categories";

  type Props = {
    rows: readonly SyncTransaction[];
    accounts: readonly SyncAccount[];
    statements: readonly SyncStatement[];
    choice: SpendChoice;
    catalog: readonly CatalogRow[];
    nowMs: number;
    onChange: (next: SpendChoice) => void;
  };

  let { rows, accounts, statements, choice, catalog, nowMs, onChange }: Props = $props();

  // The stored choice made safe for today's accounts (gone card → all accounts; no statement day → this month).
  const eff = $derived(effectiveSpendChoice(choice, accounts, statements));
  const active = $derived(eff.choice);
  const scopeName: string | null = $derived(scopeLabel(active.scope, eff.account?.displayName ?? null));
  const pickedIds: readonly string[] = $derived(scopeIds(active.scope));
  const resolved = $derived(resolveSpendChoice(active, nowMs, eff.statementDay));
  const result = $derived(
    compareSpend(scopeRows(rows, active.scope), resolved.period, resolved.basis, nowMs, active.sameDayToDate, active.hideInvestments)
  );
  const currentLabel = $derived(periodLabel(resolved.period, nowMs, scopeName));
  const scopeAccounts = $derived(
    accounts.filter((a) => a.deletedAtEpochMs === null && a.isApproved && !a.isArchived)
  );
  const cycles = $derived(
    active.scope.kind === "combined" ? cardCycleRows(accounts, statements, rows, nowMs) : []
  );
  const cycleless = $derived(
    active.scope.kind === "combined" ? cardsWithoutStatementDay(accounts, statements) : []
  );

  function dayOf(id: string): number | null {
    const account = accounts.find((a) => a.id === id);
    return account === undefined ? null : statementDayOf(account, statements);
  }

  function setScope(id: string): void {
    if (id === "__selected") {
      return;
    }
    onChange(
      id === ""
        ? withScope(active, { kind: "combined" }, null)
        : withScope(active, { kind: "account", accountId: id }, dayOf(id))
    );
  }

  function toggleAccount(id: string, checked: boolean, input: HTMLInputElement): void {
    const nextIds: string[] = nextIdsAfterToggle(pickedIds, id, checked);
    const next: ScopeChoice = ofIds(nextIds);
    const sameAccount: boolean =
      next.kind === "account" && active.scope.kind === "account" && next.accountId === active.scope.accountId;
    const sameCombined: boolean = next.kind === "combined" && active.scope.kind === "combined";
    if (sameAccount || sameCombined) {
      input.checked = pickedIds.includes(id);
      return;
    }
    onChange(withScope(active, next, next.kind === "account" ? dayOf(next.accountId) : null));
  }

  function statusLabel(status: string): string {
    switch (status.toUpperCase()) {
      case "PAID":
        return "Paid";
      case "PARTIAL":
        return "Partial";
      case "OVERDUE":
        return "Overdue";
      default:
        return "Open";
    }
  }
  const againstLabel = $derived(comparisonLabel(resolved.basis, nowMs));
  const isOpen = $derived(isPeriodOpen(resolved.period, nowMs));
  const hasCauses = $derived(
    result.topCategoryCauses.length > 0 || result.topMerchantCauses.length > 0
  );

  const headlineAgainst = $derived(
    comparisonHeadlineLabel(resolved.basis, result.comparisonDays, againstLabel)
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
    const keepCustom = active.period.kind === "custom" ? active.period : null;
    onChange({
      ...active,
      period: kind === "custom" ? (keepCustom ?? { kind: "custom", start: today, end: today }) : { kind },
    });
  }

  function setComparison(value: string): void {
    const kind = value as ComparisonChoice["kind"];
    const today: string = new Date(nowMs + 330 * 60_000).toISOString().slice(0, 10);
    const keepCustom = active.comparison.kind === "custom" ? active.comparison : null;
    onChange({
      ...active,
      comparison:
        kind === "custom" ? (keepCustom ?? { kind: "custom", start: today, end: today }) : { kind },
    });
  }

  function setRange(which: "period" | "comparison", field: "start" | "end", value: string): void {
    const current = which === "period" ? active.period : active.comparison;
    if (current.kind !== "custom" || value === "") {
      return;
    }
    const next = { ...current, [field]: value };
    if (next.end < next.start) {
      // Keep the range valid: move the other end to the picked day.
      next[field === "start" ? "end" : "start"] = value;
    }
    onChange({ ...active, [which]: next });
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
    {#if scopeAccounts.length > 0}
      <label class="field">
        Account
        <select
          class="control"
          value={active.scope.kind === "account"
            ? active.scope.accountId
            : active.scope.kind === "selected"
              ? "__selected"
              : ""}
          onchange={(e) => setScope(e.currentTarget.value)}
        >
          <option value="">All accounts</option>
          {#if active.scope.kind === "selected"}
            <option value="__selected">{active.scope.accountIds.length} accounts</option>
          {/if}
          {#each scopeAccounts as account (account.id)}
            <option value={account.id}>{account.displayName}</option>
          {/each}
        </select>
      </label>
      <fieldset class="several">
        <legend>Several accounts</legend>
        {#each scopeAccounts as account (account.id)}
          <label>
            <input
              type="checkbox"
              checked={pickedIds.includes(account.id)}
              onchange={(e) => toggleAccount(account.id, e.currentTarget.checked, e.currentTarget)}
            />
            {account.displayName}
          </label>
        {/each}
      </fieldset>
    {/if}
    <label class="field">
      Period
      <select class="control" value={active.period.kind} onchange={(e) => setPeriod(e.currentTarget.value)}>
        {#if eff.statementDay !== null}
          <option value="this_cycle">This cycle</option>
          <option value="last_cycle">Last cycle</option>
        {/if}
        <option value="this_month">This month</option>
        <option value="last_month">Last month</option>
        <option value="last_30">Last 30 days</option>
        <option value="custom">Custom range</option>
      </select>
    </label>
    {#if active.period.kind === "custom"}
      <label class="field">
        From
        <input class="control" type="date" value={active.period.start}
          onchange={(e) => setRange("period", "start", e.currentTarget.value)} />
      </label>
      <label class="field">
        To
        <input class="control" type="date" value={active.period.end}
          onchange={(e) => setRange("period", "end", e.currentTarget.value)} />
      </label>
    {/if}
    <label class="field">
      Compare with
      <select class="control" value={active.comparison.kind} onchange={(e) => setComparison(e.currentTarget.value)}>
        <option value="previous">Previous period</option>
        <option value="last_year">Same period last year</option>
        <option value="average_3">Average of last 3</option>
        <option value="custom">Custom range</option>
      </select>
    </label>
    {#if active.comparison.kind === "custom"}
      <label class="field">
        From
        <input class="control" type="date" value={active.comparison.start}
          onchange={(e) => setRange("comparison", "start", e.currentTarget.value)} />
      </label>
      <label class="field">
        To
        <input class="control" type="date" value={active.comparison.end}
          onchange={(e) => setRange("comparison", "end", e.currentTarget.value)} />
      </label>
    {/if}
    {#if isOpen}
      <label class="field">
        Days compared
        <select
          class="control"
          value={active.sameDayToDate ? "same" : "full"}
          onchange={(e) => onChange({ ...active, sameDayToDate: e.currentTarget.value === "same" })}
        >
          <option value="same">Same days so far</option>
          <option value="full">Full period</option>
        </select>
      </label>
    {/if}
  </div>
  {#if cycles.length > 0 || cycleless.length > 0}
    <h3 class="eyebrow">Card cycles</h3>
    <ul>
      {#each cycles as c (c.account.id)}
        <li>
          <span>{periodLabel(c.cycle, nowMs, c.account.displayName)}</span>
          <span class="tabular">
            {formatInrMajor(c.spendMinor)} so far · {days(c.daysLeft)} left{#if c.lastStatement}
              · Last bill {formatInrMajor(c.lastStatement.totalDueMinor)} · due {formatDateOnly(c.lastStatement.dueDateEpochMs)}
              · {statusLabel(c.lastStatement.status)}{/if}
          </span>
        </li>
      {/each}
      {#each cycleless as account (account.id)}
        <li>
          <span>{account.displayName}</span>
          <span class="sub">Set a statement day on the phone to see this card's cycle</span>
        </li>
      {/each}
    </ul>
  {/if}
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

  .several {
    flex-basis: 100%;
    border: 0;
    margin: 0;
    padding: 0;
    display: grid;
    gap: calc(var(--space) * 0.5);
  }

  .several legend {
    color: var(--c-text-secondary);
    font-size: 0.75rem;
    font-weight: 600;
    letter-spacing: 0.04em;
    text-transform: uppercase;
  }

  .several label {
    min-height: 44px;
    display: flex;
    align-items: center;
    gap: var(--space);
  }
</style>
