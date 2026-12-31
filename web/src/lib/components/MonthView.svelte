<script lang="ts">
  import { onMount } from "svelte";
  import { categoryBurns, daysInMonth, debitBucket, monthBounds, sumSpendByCategory } from "../analytics/aggregates";
  import { cardCycleRows, cardsWithoutStatementDay } from "../analytics/cardCycles";
  import { DEFAULT_DASHBOARD_FILTERS } from "../analytics/dashboardFilters";
  import { causeRows, cumulativeByDay, firstOverBudgetDay, type CauseRow } from "../analytics/monthReport";
  import {
    comparisonLabel,
    effectiveSpendChoice,
    periodLabel,
    resolveSpendChoice,
    scopeIds,
    scopeLabel,
    scopeRows,
    type SpendChoice,
  } from "../analytics/spendChoice";
  import {
    addDays,
    calendarMonth,
    compareSpend,
    comparisonHeadlineLabel,
    daysBetween,
    merchantKey,
    type SpendPeriod,
  } from "../analytics/spendComparison";
  import { totalBudgetMinor } from "../budgets/categoryBudgets";
  import { labelCategory } from "../categories";
  import { formatDateOnly, formatInrWhole } from "../format/money";
  import { hrefFor, navigate, readRoute } from "../router";
  import { istDayOfMonth, istEpochMs, istMonthKey, shiftMonthKey } from "../spends/istTime";
  import { dashboardFilters } from "../store/dashboardFilters.svelte";
  import { ledger } from "../store/ledger.svelte";
  import { organise } from "../store/organise.svelte";
  import { spendChoice } from "../store/spendChoice.svelte";
  import BudgetBar from "./ds/BudgetBar.svelte";
  import Button from "./ds/Button.svelte";
  import EmptyState from "./ds/EmptyState.svelte";
  import Icon from "./ds/Icon.svelte";
  import PageHeader from "./ds/PageHeader.svelte";
  import Segmented from "./ds/Segmented.svelte";
  import Skeleton from "./ds/Skeleton.svelte";
  import { categoryVisual } from "./ds/logic";
  import BridgeCard from "./month/BridgeCard.svelte";
  import ComparePanel from "./month/ComparePanel.svelte";
  import InsightStrip from "./month/InsightStrip.svelte";

  type Tab = "changed" | "budgets" | "adds";

  function monthFromRoute(): string | null {
    const route = readRoute();
    return route.name === "month" ? route.month : null;
  }

  /** Set when a month was opened by route; otherwise the saved period applies. */
  let routeMonth: string | null = $state(monthFromRoute());
  let tab: Tab = $state("changed");
  let compareOpen: boolean = $state(false);
  let now: number = $state(Date.now());

  onMount(() => {
    const onRoute = (): void => {
      if (readRoute().name === "month") routeMonth = monthFromRoute();
    };
    window.addEventListener("hashchange", onRoute);
    const clock: ReturnType<typeof setInterval> = setInterval(() => (now = Date.now()), 60_000);
    return () => {
      window.removeEventListener("hashchange", onRoute);
      clearInterval(clock);
    };
  });

  const eff = $derived(effectiveSpendChoice(spendChoice.choice, ledger.activeAccounts, ledger.activeStatements));
  const active: SpendChoice = $derived(eff.choice);
  const override: SpendPeriod | undefined = $derived(
    routeMonth === null ? undefined : calendarMonth(Number(routeMonth.slice(0, 4)), Number(routeMonth.slice(5, 7))),
  );
  const resolved = $derived(resolveSpendChoice(active, now, eff.statementDay, override));
  const period: SpendPeriod = $derived(resolved.period);
  const startMs: number = $derived(istEpochMs(period.startDate, "00:00"));
  const scopeName: string | null = $derived(scopeLabel(active.scope, eff.account?.displayName ?? null));
  const scoped = $derived(scopeRows(ledger.activeRows, active.scope));
  const result = $derived(
    compareSpend(scoped, period, resolved.basis, now, active.sameDayToDate, active.hideInvestments),
  );
  const net: number = $derived(result.current.netMinor);
  const label: string = $derived(periodLabel(period, now, scopeName));
  const against: string = $derived(
    comparisonHeadlineLabel(resolved.basis, result.comparisonDays, comparisonLabel(resolved.basis, now)),
  );
  const endInclusive: string = $derived(addDays(period.endDateExclusive, -1));
  const elapsedEnd: string = $derived(addDays(period.startDate, Math.max(result.currentDays - 1, 0)));

  const currentMonthKey: string = $derived(istMonthKey(now));
  const isMonth: boolean = $derived(period.kind === "month");
  // Budgets are monthly caps over every account, like the phone.
  const budgetMonth: string = $derived(isMonth ? period.startDate.slice(0, 7) : currentMonthKey);
  const budgetYear: number = $derived(Number(budgetMonth.slice(0, 4)));
  const budgetMonthIndex: number = $derived(Number(budgetMonth.slice(5, 7)) - 1);
  const budgets = $derived(organise.budgets);
  const budgetTotal: number = $derived(totalBudgetMinor(budgets));
  const hasBudget: boolean = $derived(budgetTotal > 0 && isMonth && active.scope.kind === "combined");
  const monthSpends = $derived.by(() => {
    const bounds = monthBounds(budgetYear, budgetMonthIndex);
    return sumSpendByCategory(ledger.activeRows, bounds.startMs, bounds.endMs, active.hideInvestments);
  });
  const burns = $derived(categoryBurns(monthSpends, budgets, new Date(now), budgetYear, budgetMonthIndex));
  const budgeted = $derived(burns.filter((row) => row.budgetMinor !== null));
  const unbudgeted = $derived(burns.filter((row) => row.budgetMinor === null));
  const pacePercent: number | null = $derived(
    budgetMonth === currentMonthKey
      ? Math.round((istDayOfMonth(now) / daysInMonth(budgetYear, budgetMonthIndex)) * 100)
      : null,
  );

  const categoryChanges: CauseRow<string | null>[] = $derived(
    causeRows(result.current.byCategory, result.comparison.byCategory),
  );
  const merchantChanges = $derived(causeRows(result.current.byMerchant, result.comparison.byMerchant).slice(0, 10));
  const cumulative: number[] = $derived(
    cumulativeByDay(
      active.hideInvestments ? scoped.filter((row) => debitBucket(row) !== "investment") : scoped,
      startMs,
      result.currentDays,
    ),
  );
  const overDay: number | null = $derived(firstOverBudgetDay(cumulative, hasBudget ? budgetTotal : null));
  const chartMax: number = $derived(Math.max(1, hasBudget ? budgetTotal : 0, ...cumulative));

  const cycles = $derived(
    active.scope.kind === "combined"
      ? cardCycleRows(ledger.activeAccounts, ledger.activeStatements, ledger.activeRows, now)
      : [],
  );
  const cycleless = $derived(
    active.scope.kind === "combined" ? cardsWithoutStatementDay(ledger.activeAccounts, ledger.activeStatements) : [],
  );

  const budgetLine: string | null = $derived.by(() => {
    if (!hasBudget) return null;
    const left: number = budgetTotal - net;
    return left >= 0
      ? `${formatInrWhole(left)} left of your ${formatInrWhole(budgetTotal)} budget`
      : `${formatInrWhole(-left)} over your ${formatInrWhole(budgetTotal)} budget`;
  });
  const compareLine: string = $derived(
    result.deltaMinor === 0
      ? `The same as ${against}`
      : `${formatInrWhole(Math.abs(result.deltaMinor))} ${result.deltaMinor > 0 ? "more" : "less"} than ${against}`,
  );
  const chartTakeaway: string = $derived.by(() => {
    if (!hasBudget) return `${formatInrWhole(net)} net spend, day by day.`;
    if (overDay === null) return `Under your budget so far. ${formatInrWhole(budgetTotal - net)} left.`;
    return `Went past your budget on ${dayName(overDay)}.`;
  });

  const tabOptions: { value: Tab; label: string }[] = [
    { value: "changed", label: "What changed" },
    { value: "budgets", label: "Budgets" },
    { value: "adds", label: "Adds up" },
  ];

  function dayName(index: number): string {
    return formatDateOnly(istEpochMs(addDays(period.startDate, index), "12:00"));
  }

  function signed(minor: number): string {
    if (minor === 0) return "Same";
    return `${minor > 0 ? "+" : "−"}${formatInrWhole(Math.abs(minor))}`;
  }

  function merchantLabel(key: string): string {
    return key === merchantKey(null)
      ? "Unknown merchant"
      : key.split(" ").map((word) => word.charAt(0).toUpperCase() + word.slice(1)).join(" ");
  }

  function openSpends(categoryId: string | null | undefined, search: string = ""): void {
    dashboardFilters.setFilters({
      ...DEFAULT_DASHBOARD_FILTERS,
      dateFrom: period.startDate,
      dateTo: result.currentDays > 0 ? elapsedEnd : endInclusive,
      accountIds: [...scopeIds(active.scope)],
      searchQuery: search,
      uncategorizedOnly: categoryId === null,
      categoryFilter: categoryId ?? "all",
    });
    navigate({ name: "ledger" });
  }

  function step(months: number): void {
    navigate({ name: "month", month: shiftMonthKey(period.startDate.slice(0, 7), months) });
  }

  function changeChoice(next: SpendChoice, periodPicked: boolean): void {
    spendChoice.set(next);
    if (periodPicked && routeMonth !== null) navigate({ name: "month", month: null });
  }
</script>

<section class="page">
  <PageHeader title={label} sub={`${formatDateOnly(istEpochMs(period.startDate, "12:00"))} to ${formatDateOnly(istEpochMs(endInclusive, "12:00"))}. Day ${result.currentDays} of ${daysBetween(period.startDate, period.endDateExclusive)}.`}>
    {#snippet actions()}
      {#if isMonth}
        <Button variant="ghost" size="m" onclick={() => step(-1)}>Previous month</Button>
        <Button variant="ghost" size="m" disabled={period.startDate.slice(0, 7) >= currentMonthKey} onclick={() => step(1)}>Next month</Button>
      {/if}
    {/snippet}
  </PageHeader>

  {#if ledger.isLoading && ledger.rows.size === 0}
    <div class="loading" aria-label="Loading this month">
      <Skeleton width="min(320px, 100%)" height="var(--space-64)" />
      <Skeleton height="var(--space-40)" />
    </div>
  {:else if ledger.activeRows.length === 0}
    <EmptyState title="No spends for this month yet" body="Approved spends show here. Approve what is waiting in Inbox, or refresh.">
      {#snippet actions()}
        <Button variant="secondary" size="m" onclick={() => void ledger.refresh()}>Refresh</Button>
      {/snippet}
    </EmptyState>
  {:else}
    <div class="hero">
      <div class="figures">
        <p class="amount tabular">{formatInrWhole(net)}</p>
        {#if budgetLine}<p class="line">{budgetLine}</p>{/if}
        <p class="line muted">{compareLine}</p>
        {#if result.showPerDay}
          <p class="muted small">
            {formatInrWhole(result.currentPerDayMinor)} a day over {result.currentDays} days, against
            {formatInrWhole(result.comparisonPerDayMinor)} a day over {result.comparisonDays}.
          </p>
        {/if}
      </div>
      <Button variant="secondary" size="m" icon="sliders-horizontal" onclick={() => (compareOpen = true)}>Compare</Button>
    </div>

    <div class="tabs">
      <Segmented label="Month view" options={tabOptions} value={tab} onchange={(value: Tab) => (tab = value)} />
    </div>

    <div class="grid">
      <div class="main">
        {#if tab === "changed"}
          <p class="muted small">By category, before refunds and cashback, against {against}. Open a row to see its spends.</p>
          {#if categoryChanges.length === 0}
            <p class="muted">No spends in this period or the comparison.</p>
          {:else}
            <table class="changes">
              <thead>
                <tr>
                  <th scope="col">Category</th>
                  <th scope="col" class="num">Before</th>
                  <th scope="col" class="num">Now</th>
                  <th scope="col" class="num">Change</th>
                </tr>
              </thead>
              <tbody>
                {#each categoryChanges as row (row.key ?? "none")}
                  {@const visual = categoryVisual(row.key)}
                  <tr>
                    <th scope="row">
                      <button type="button" class="cat" onclick={() => openSpends(row.key)}>
                        <span class="glyph" style:color={visual.fg} aria-hidden="true"><Icon name={visual.icon} size="sm" /></span>
                        {labelCategory(row.key, ledger.categories)}
                      </button>
                    </th>
                    <td class="num">{formatInrWhole(row.previousMinor)}</td>
                    <td class="num">{formatInrWhole(row.currentMinor)}</td>
                    <td class="num change">{signed(row.changeMinor)}</td>
                  </tr>
                {/each}
              </tbody>
            </table>
          {/if}

          {#if merchantChanges.length > 0}
            <h3 class="sub-head">By merchant, after refunds and cashback</h3>
            <table class="changes">
              <thead>
                <tr>
                  <th scope="col">Merchant</th>
                  <th scope="col" class="num">Now</th>
                  <th scope="col" class="num">Change</th>
                </tr>
              </thead>
              <tbody>
                {#each merchantChanges as row (row.key)}
                  <tr>
                    <th scope="row">
                      <button type="button" class="cat" onclick={() => openSpends(undefined, row.key === merchantKey(null) ? "" : row.key)}>
                        {merchantLabel(row.key)}
                      </button>
                    </th>
                    <td class="num">{formatInrWhole(row.currentMinor)}</td>
                    <td class="num change">{signed(row.changeMinor)}</td>
                  </tr>
                {/each}
              </tbody>
            </table>
          {/if}

          <InsightStrip
            rows={ledger.activeRows}
            accounts={ledger.activeAccounts}
            statements={ledger.activeStatements}
            {budgets}
            catalog={ledger.categories}
            choice={spendChoice.choice}
            periodOverride={override}
            nowMs={now}
            onSetTags={(id, note, tags) => void ledger.setAnnotations(id, note, tags)}
            onSetCategory={(id, categoryId) => void ledger.setCategory(id, categoryId)}
          />
        {:else if tab === "budgets"}
          {#if !isMonth || active.scope.kind !== "combined"}
            <p class="muted small">Budgets are monthly and count every account.</p>
          {/if}
          {#if budgeted.length === 0 && unbudgeted.length === 0}
            <EmptyState title="No budgets yet" body="Set a monthly cap for a category and it shows here with how much is left.">
              {#snippet actions()}
                <Button variant="secondary" size="m" onclick={() => navigate({ name: "organise", tab: "budgets" })}>Set budgets</Button>
              {/snippet}
            </EmptyState>
          {:else}
            <div class="budget-list">
              {#each budgeted as row (row.categoryId)}
                <BudgetBar
                  categoryId={row.categoryId}
                  label={labelCategory(row.categoryId, ledger.categories)}
                  spentMinor={row.spentMinor}
                  capMinor={row.budgetMinor ?? 0}
                  {pacePercent}
                  caption={row.remainingMinor !== null && row.remainingMinor < 0 ? `${formatInrWhole(-row.remainingMinor)} over` : undefined}
                />
              {/each}
            </div>
            {#if unbudgeted.length > 0}
              <h3 class="sub-head">No budget</h3>
              <ul class="plain">
                {#each unbudgeted as row (row.categoryId ?? "none")}
                  <li><span>{labelCategory(row.categoryId, ledger.categories)}</span><span class="tabular">{formatInrWhole(row.spentMinor)}</span></li>
                {/each}
              </ul>
            {/if}
            <p class="muted small"><button type="button" class="link" onclick={() => navigate({ name: "organise", tab: "budgets" })}>Edit budgets</button></p>
          {/if}
        {:else}
          <BridgeCard
            rows={ledger.activeRows}
            accounts={ledger.activeAccounts}
            statements={ledger.activeStatements}
            choice={spendChoice.choice}
            periodOverride={override}
            nowMs={now}
            onChange={(next) => changeChoice(next, false)}
            onSetTags={(id, note, tags) => void ledger.setAnnotations(id, note, tags)}
          />
        {/if}
      </div>

      <aside class="side">
        {#if tab === "changed"}
          <section class="card" aria-labelledby="chart-title">
            <h3 id="chart-title">{chartTakeaway}</h3>
            {#if hasBudget}<p class="muted small">Dashed line: budget of {formatInrWhole(budgetTotal)}.</p>{/if}
            <div class="chart" role="presentation">
              {#each cumulative as value, i (i)}
                <span
                  class="bar"
                  class:over={hasBudget && value > budgetTotal}
                  class:today={i === cumulative.length - 1}
                  style:height={`${Math.max(2, (value / chartMax) * 100)}%`}
                ></span>
              {/each}
              {#if hasBudget}
                <span class="budget-line" style:bottom={`${(budgetTotal / chartMax) * 100}%`}></span>
              {/if}
            </div>
            <details>
              <summary>See it day by day</summary>
              <table class="days">
                <thead><tr><th scope="col">Day</th><th scope="col" class="num">Running total</th></tr></thead>
                <tbody>
                  {#each cumulative as value, i (i)}
                    <tr><td>{dayName(i)}</td><td class="num tabular">{formatInrWhole(value)}</td></tr>
                  {/each}
                </tbody>
              </table>
            </details>
          </section>

          {#if cycles.length > 0 || cycleless.length > 0}
            <section class="card" aria-labelledby="cycles-title">
              <h3 id="cycles-title">Card cycles</h3>
              <ul class="plain">
                {#each cycles as row (row.account.id)}
                  <li class="stack">
                    <a href={hrefFor({ name: "card", accountId: row.account.id })}>{periodLabel(row.cycle, now, row.account.displayName)}</a>
                    <span class="muted small tabular">
                      {formatInrWhole(row.spendMinor)} so far, {row.daysLeft} {row.daysLeft === 1 ? "day" : "days"} left{row.lastStatement
                        ? `. Last bill ${formatInrWhole(row.lastStatement.totalDueMinor)}, due ${formatDateOnly(row.lastStatement.dueDateEpochMs)}, ${row.lastStatement.status.toLowerCase()}`
                        : ""}
                    </span>
                  </li>
                {/each}
                {#each cycleless as account (account.id)}
                  <li class="stack">
                    <a href={hrefFor({ name: "card", accountId: account.id })}>{account.displayName}</a>
                    <span class="muted small">Set a statement day to see this card's cycle.</span>
                  </li>
                {/each}
              </ul>
            </section>
          {/if}
        {:else}
          <section class="card note">
            <p>Only approved spends count. Card bills are left out so nothing counts twice.</p>
          </section>
        {/if}
      </aside>
    </div>
  {/if}
</section>

{#if compareOpen}
  <ComparePanel
    choice={spendChoice.choice}
    accounts={ledger.activeAccounts}
    statements={ledger.activeStatements}
    nowMs={now}
    onchange={changeChoice}
    onclose={() => (compareOpen = false)}
  />
{/if}

<style>
  .page {
    display: grid;
    gap: var(--space-24);
    padding-bottom: var(--space-48);
  }

  .loading {
    display: grid;
    gap: var(--space-12);
  }

  .hero {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: var(--space-16);
  }

  .figures {
    display: grid;
    gap: var(--space-4);
  }

  .amount {
    margin: 0;
    font: var(--v3-type-amount-hero);
  }

  .line {
    margin: 0;
    font: var(--v3-type-body-l);
  }

  .muted {
    margin: 0;
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }

  .small {
    font: var(--v3-type-body-s);
  }

  .tabular {
    font-variant-numeric: tabular-nums;
  }

  .grid {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(260px, 340px);
    gap: var(--space-24);
    align-items: start;
  }

  .main,
  .side {
    display: grid;
    gap: var(--space-12);
    min-width: 0;
  }

  .changes {
    width: 100%;
    border-collapse: collapse;
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-lg);
    background: var(--v3-surface-1);
    font: var(--v3-type-body-m);
  }

  .changes th,
  .changes td {
    padding: var(--space-12) var(--space-16);
    border-top: 1px solid var(--v3-line-soft);
    text-align: left;
  }

  .changes thead th {
    border-top: 0;
    color: var(--v3-text-2);
    font: var(--v3-type-label-s);
  }

  .num {
    text-align: right !important;
    font-variant-numeric: tabular-nums;
    white-space: nowrap;
  }

  .change {
    font-weight: 600;
  }

  .cat {
    display: inline-flex;
    align-items: center;
    gap: var(--space-8);
    padding: 0;
    border: 0;
    background: transparent;
    color: var(--v3-text-1);
    font: inherit;
    text-align: left;
    cursor: pointer;
  }

  .cat:hover {
    text-decoration: underline;
  }

  .cat:focus-visible {
    outline: 2px solid var(--c-focus-ring);
    outline-offset: 2px;
  }

  .glyph {
    display: inline-grid;
    place-items: center;
  }

  .budget-list {
    display: grid;
    gap: var(--space-16);
  }

  .sub-head {
    margin: var(--space-8) 0 0;
    font: var(--v3-type-title-m);
  }

  .plain {
    display: grid;
    margin: 0;
    padding: 0;
    list-style: none;
  }

  .plain li {
    display: flex;
    justify-content: space-between;
    padding: var(--space-12) 0;
    border-top: 1px solid var(--v3-line-soft);
  }

  .plain li.stack {
    display: grid;
    gap: var(--space-4);
  }

  .plain a {
    color: inherit;
  }

  .card {
    display: grid;
    gap: var(--space-12);
    padding: var(--space-16) var(--space-20);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-lg);
    background: var(--v3-surface-1);
  }

  .card h3,
  .card p {
    margin: 0;
  }

  .card h3 {
    font: var(--v3-type-title-m);
  }

  .card.note p {
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }

  .chart {
    position: relative;
    display: flex;
    align-items: flex-end;
    gap: 2px;
    height: calc(var(--space-64) * 2);
    border-bottom: 1px solid var(--v3-line-soft);
  }

  .bar {
    flex: 1;
    min-height: 2px;
    border-radius: var(--radius-xs) var(--radius-xs) 0 0;
    background: var(--v3-text-3);
  }

  .bar.over {
    background: var(--v3-state-over);
  }

  .bar.today {
    background: var(--v3-text-1);
  }

  .budget-line {
    position: absolute;
    left: 0;
    right: 0;
    border-top: 1px dashed var(--v3-text-2);
  }

  details summary {
    cursor: pointer;
    font: var(--v3-type-label-m);
  }

  .days {
    width: 100%;
    margin-top: var(--space-8);
    border-collapse: collapse;
    font: var(--v3-type-body-s);
  }

  .days th,
  .days td {
    padding: var(--space-4) 0;
    text-align: left;
  }

  .link {
    padding: 0;
    border: 0;
    background: transparent;
    color: var(--v3-text-1);
    font: inherit;
    text-decoration: underline;
    cursor: pointer;
  }

  @media (max-width: 899px) {
    .grid {
      grid-template-columns: minmax(0, 1fr);
    }
  }
</style>
