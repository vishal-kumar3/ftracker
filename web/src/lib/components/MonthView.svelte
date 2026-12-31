<script lang="ts">
  import { onMount } from "svelte";
  import {
    categoryBurns,
    daysInMonth,
    monthlyBurn,
    sumSpendByCategory,
  } from "../analytics/aggregates";
  import {
    addsUp,
    categoryChanges,
    comparisonWindows,
    cumulativeByDay,
    firstOverBudgetDay,
    type CompareWith,
  } from "../analytics/monthReport";
  import { DEFAULT_DASHBOARD_FILTERS } from "../analytics/dashboardFilters";
  import { loadBudgets, totalBudgetMinor } from "../budgets/categoryBudgets";
  import { labelCategory } from "../categories";
  import { formatInrWhole } from "../format/money";
  import { navigate, readRoute } from "../router";
  import { DAY_MS, MONTH_NAMES, istDateKey, istDayOfMonth, istMonthKey, monthTitle, shiftMonthKey } from "../spends/istTime";
  import { dashboardFilters } from "../store/dashboardFilters.svelte";
  import { ledger } from "../store/ledger.svelte";
  import { spendChoice } from "../store/spendChoice.svelte";
  import BudgetBar from "./ds/BudgetBar.svelte";
  import Button from "./ds/Button.svelte";
  import EmptyState from "./ds/EmptyState.svelte";
  import Icon from "./ds/Icon.svelte";
  import PageHeader from "./ds/PageHeader.svelte";
  import Segmented from "./ds/Segmented.svelte";
  import Skeleton from "./ds/Skeleton.svelte";
  import { categoryVisual } from "./ds/logic";
  import ComparePanel from "./month/ComparePanel.svelte";

  type Tab = "changed" | "budgets" | "adds";

  function monthFromRoute(): string {
    const route = readRoute();
    return route.name === "month" && route.month !== null ? route.month : istMonthKey(Date.now());
  }

  let monthKey: string = $state(monthFromRoute());
  let tab: Tab = $state("changed");
  let compareWith: CompareWith = $state("month_before");
  let sameDays: boolean = $state(true);
  let accountId: string = $state("");
  let compareOpen: boolean = $state(false);
  let now: number = $state(Date.now());

  onMount(() => {
    const onRoute = (): void => {
      const route = readRoute();
      if (route.name === "month") monthKey = monthFromRoute();
    };
    window.addEventListener("hashchange", onRoute);
    const clock: ReturnType<typeof setInterval> = setInterval(() => (now = Date.now()), 60_000);
    return () => {
      window.removeEventListener("hashchange", onRoute);
      clearInterval(clock);
    };
  });

  const currentKey: string = $derived(istMonthKey(now));
  const isCurrent: boolean = $derived(monthKey === currentKey);
  const year: number = $derived(Number(monthKey.slice(0, 4)));
  const monthIndex: number = $derived(Number(monthKey.slice(5, 7)) - 1);
  const compareKey: string = $derived(
    compareWith === "month_before" ? shiftMonthKey(monthKey, -1) : `${year - 1}-${monthKey.slice(5, 7)}`,
  );
  const windows = $derived(comparisonWindows(monthKey, compareWith, sameDays, now, currentKey));
  const elapsedDays: number = $derived(Math.round((windows.current.endMs - windows.current.startMs) / DAY_MS));
  const totalDays: number = $derived(daysInMonth(year, monthIndex));
  const hideInvestments: boolean = $derived(spendChoice.choice.hideInvestments);
  const scopedRows = $derived(accountId === "" ? ledger.activeRows : ledger.activeRows.filter((row) => row.accountId === accountId));

  const net: number = $derived(monthlyBurn(scopedRows, windows.current.startMs, windows.current.endMs, hideInvestments));
  const previousNet: number = $derived(monthlyBurn(scopedRows, windows.previous.startMs, windows.previous.endMs, hideInvestments));
  const delta: number = $derived(net - previousNet);
  const compareName: string = $derived(monthTitle(compareKey).replace(/ \d{4}$/, ""));
  const budgets = $derived(loadBudgets());
  const budgetTotal: number = $derived(totalBudgetMinor(budgets));
  const hasBudget: boolean = $derived(budgetTotal > 0);
  const remaining: number = $derived(budgetTotal - net);

  const spends = $derived(sumSpendByCategory(scopedRows, windows.current.startMs, windows.current.endMs, hideInvestments));
  const previousSpends = $derived(sumSpendByCategory(scopedRows, windows.previous.startMs, windows.previous.endMs, hideInvestments));
  const changes = $derived(categoryChanges(spends, previousSpends));
  const topRise = $derived(changes.find((row) => row.changeMinor > 0));
  const topFall = $derived([...changes].reverse().find((row) => row.changeMinor < 0));
  const report = $derived(addsUp(scopedRows, windows.current.startMs, windows.current.endMs, hideInvestments));

  const cumulative: number[] = $derived(cumulativeByDay(scopedRows, windows.current.startMs, elapsedDays));
  const overDay: number | null = $derived(firstOverBudgetDay(cumulative, hasBudget ? budgetTotal : null));
  const chartMax: number = $derived(Math.max(1, budgetTotal, cumulative[cumulative.length - 1] ?? 0));

  const burns = $derived(categoryBurns(spends, budgets, new Date(now), year, monthIndex));
  const budgeted = $derived(burns.filter((row) => row.budgetMinor !== null));
  const unbudgeted = $derived(burns.filter((row) => row.budgetMinor === null));
  const pacePercent: number | null = $derived(isCurrent ? Math.round((istDayOfMonth(now) / totalDays) * 100) : null);

  const accountLabel: string = $derived(
    accountId === "" ? "all accounts" : ledger.accountName(accountId) ?? "one account",
  );
  const subLine: string = $derived(
    `1 to ${elapsedDays} ${MONTH_NAMES[monthIndex]}, ${accountLabel}.${isCurrent ? ` Day ${elapsedDays} of ${totalDays}.` : ""}`,
  );
  const budgetLine: string | null = $derived.by(() => {
    if (!hasBudget) return null;
    return remaining >= 0
      ? `${formatInrWhole(remaining)} left of your ${formatInrWhole(budgetTotal)} budget`
      : `${formatInrWhole(-remaining)} over your ${formatInrWhole(budgetTotal)} budget`;
  });
  const compareLine: string = $derived(
    delta === 0
      ? `The same as ${sameDays ? `the same ${elapsedDays} days of ` : ""}${compareName}`
      : `${formatInrWhole(delta)} ${delta > 0 ? "more" : "less"} than ${sameDays ? `the same ${elapsedDays} days of ` : ""}${compareName}`,
  );
  const changeTakeaway: string = $derived.by(() => {
    if (topRise !== undefined && (topFall === undefined || topRise.changeMinor >= -topFall.changeMinor)) {
      return `${labelCategory(topRise.categoryId, ledger.categories)} rose the most, by ${formatInrWhole(topRise.changeMinor)}.`;
    }
    if (topFall !== undefined) {
      return `${labelCategory(topFall.categoryId, ledger.categories)} fell the most, by ${formatInrWhole(-topFall.changeMinor)}.`;
    }
    return "Nothing moved against the comparison.";
  });
  const chartTakeaway: string = $derived.by(() => {
    if (!hasBudget) return "No budget set for this month. Set one under Organise to see the pace.";
    if (overDay === null) return `Under your budget so far. ${formatInrWhole(remaining)} left.`;
    return `Went past your budget on ${overDay + 1} ${MONTH_NAMES[monthIndex]}.`;
  });

  const addsRows: { label: string; amount: number; sign: string; note?: string }[] = $derived([
    { label: "Money out of your accounts", amount: report.moneyOutMinor, sign: "" },
    { label: "Moved to your own savings", amount: report.ownSavingsMinor, sign: "−" },
    { label: "Card bills paid, spends already counted", amount: report.cardBillsMinor, sign: "−" },
    { label: "Investments", amount: report.investmentsMinor, sign: "", note: hideInvestments ? "Left out of spend" : "Counted in spend" },
  ]);
  const addsTotals: { label: string; amount: number; sign?: string; strong?: boolean }[] = $derived([
    { label: "Spent", amount: report.spentMinor, strong: true },
    { label: "Refunds and cashback", amount: report.refundsMinor, sign: "−" },
    { label: "Net spend", amount: report.netSpendMinor, strong: true },
    { label: "One-off spends", amount: report.oneOffMinor, sign: "−" },
    { label: "Everyday spend", amount: report.everydayMinor, strong: true },
  ]);

  const tabOptions: { value: Tab; label: string }[] = [
    { value: "changed", label: "What changed" },
    { value: "budgets", label: "Budgets" },
    { value: "adds", label: "Adds up" },
  ];

  function signedChange(minor: number): string {
    if (minor === 0) return "Same";
    return `${minor > 0 ? "+" : "−"}${formatInrWhole(minor)}`;
  }

  function openCategory(categoryId: string | null): void {
    dashboardFilters.setFilters({
      ...DEFAULT_DASHBOARD_FILTERS,
      dateFrom: istDateKey(windows.current.startMs),
      dateTo: istDateKey(windows.current.endMs - 1),
      accountIds: accountId === "" ? [] : [accountId],
      uncategorizedOnly: categoryId === null,
      categoryFilter: categoryId ?? "all",
    });
    navigate({ name: "ledger" });
  }

  function goToMonth(key: string): void {
    navigate({ name: "month", month: key });
  }
</script>

<section class="page">
  <PageHeader title={monthTitle(monthKey).replace(/ \d{4}$/, "")} sub={subLine}>
    {#snippet actions()}
      <Button variant="ghost" size="m" onclick={() => goToMonth(shiftMonthKey(monthKey, -1))}>Previous month</Button>
      <Button variant="ghost" size="m" disabled={monthKey >= currentKey} onclick={() => goToMonth(shiftMonthKey(monthKey, 1))}>Next month</Button>
    {/snippet}
  </PageHeader>

  {#if ledger.isLoading && ledger.rows.size === 0}
    <div class="loading" aria-label="Loading this month">
      <Skeleton width="min(320px, 100%)" height="var(--space-64)" />
      <Skeleton height="var(--space-40)" />
    </div>
  {:else if ledger.activeRows.length === 0}
    <EmptyState title="No spends for this month yet" body="Approved spends from your phone show here. Refresh after approving on the phone.">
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
      </div>
      <Button variant="secondary" size="m" icon="sliders-horizontal" onclick={() => (compareOpen = true)}>Compare</Button>
    </div>

    <div class="tabs">
      <Segmented label="Month view" options={tabOptions} value={tab} onchange={(value: Tab) => (tab = value)} />
    </div>

    <div class="grid">
      <div class="main">
        {#if tab === "changed"}
          <p class="takeaway">{changeTakeaway}</p>
          <p class="muted small">By category against {sameDays ? `the same ${elapsedDays} days of ` : ""}{compareName}. Open a row to see its spends.</p>
          {#if changes.length === 0}
            <p class="muted">No spends in this month or the comparison month.</p>
          {:else}
            <table class="changes">
              <thead>
                <tr>
                  <th scope="col">Category</th>
                  <th scope="col" class="num">{compareName}</th>
                  <th scope="col" class="num">{MONTH_NAMES[monthIndex]}</th>
                  <th scope="col" class="num">Change</th>
                  <th scope="col"><span class="visually-hidden">Open</span></th>
                </tr>
              </thead>
              <tbody>
                {#each changes as row (row.categoryId ?? "none")}
                  {@const visual = categoryVisual(row.categoryId)}
                  <tr>
                    <th scope="row">
                      <button type="button" class="cat" onclick={() => openCategory(row.categoryId)}>
                        <span class="glyph" style:color={visual.fg} aria-hidden="true"><Icon name={visual.icon} size="sm" /></span>
                        {labelCategory(row.categoryId, ledger.categories)}
                      </button>
                    </th>
                    <td class="num">{formatInrWhole(row.previousMinor)}</td>
                    <td class="num">{formatInrWhole(row.currentMinor)}</td>
                    <td class="num change">{signedChange(row.changeMinor)}</td>
                    <td class="chev"><Icon name="chevron-right" size="sm" /></td>
                  </tr>
                {/each}
              </tbody>
            </table>
          {/if}
        {:else if tab === "budgets"}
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
                  pacePercent={pacePercent}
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
          <div class="adds">
            <h3>How {MONTH_NAMES[monthIndex]} adds up</h3>
            <dl class="adds-list">
              {#each addsRows as row (row.label)}
                <div class="line-item">
                  <dt>{row.label}{row.note ? ` · ${row.note}` : ""}</dt>
                  <dd class="tabular">{row.sign}{formatInrWhole(row.amount)}</dd>
                </div>
              {/each}
              {#each addsTotals as row (row.label)}
                <div class="line-item" class:strong={row.strong}>
                  <dt>{row.label}</dt>
                  <dd class="tabular">{row.sign ?? ""}{formatInrWhole(row.amount)}</dd>
                </div>
              {/each}
            </dl>
          </div>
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
            <div class="axis muted small"><span>1 {MONTH_NAMES[monthIndex].slice(0, 3)}</span><span>{elapsedDays} {MONTH_NAMES[monthIndex].slice(0, 3)}</span></div>
            <details>
              <summary>See it day by day</summary>
              <table class="days">
                <thead><tr><th scope="col">Day</th><th scope="col" class="num">Running total</th></tr></thead>
                <tbody>
                  {#each cumulative as value, i (i)}
                    <tr><td>{i + 1} {MONTH_NAMES[monthIndex].slice(0, 3)}</td><td class="num tabular">{formatInrWhole(value)}</td></tr>
                  {/each}
                </tbody>
              </table>
            </details>
          </section>
        {:else}
          <section class="card note">
            <p>Only approved spends count. Card bills are left out so nothing counts twice.</p>
          </section>
          <section class="card note">
            <p>Everyday spend leaves out one-offs. Mark a spend as one-off, or undo it, from its row in Spends.</p>
          </section>
        {/if}
      </aside>
    </div>
  {/if}
</section>

{#if compareOpen}
  <ComparePanel
    {compareWith}
    {sameDays}
    {accountId}
    accounts={ledger.approvedAccounts}
    onchange={(next) => {
      compareWith = next.compareWith;
      sameDays = next.sameDays;
      accountId = next.accountId;
    }}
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

  .takeaway {
    margin: 0;
    font: var(--v3-type-title-m);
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

  .chev {
    width: var(--space-24);
    color: var(--v3-text-2);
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

  .sub-head,
  .adds h3 {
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

  .adds {
    display: grid;
    gap: var(--space-12);
    padding: var(--space-24);
    border-radius: var(--radius-lg);
    background: var(--v3-surface-1);
  }

  .adds-list {
    display: grid;
    margin: 0;
  }

  .line-item {
    display: flex;
    justify-content: space-between;
    gap: var(--space-16);
    padding: var(--space-12) 0;
    border-top: 1px solid var(--v3-line-soft);
  }

  .line-item.strong {
    font-weight: 600;
  }

  .line-item dt,
  .line-item dd {
    margin: 0;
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

  .axis {
    display: flex;
    justify-content: space-between;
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

  .visually-hidden {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip: rect(0 0 0 0);
  }

  @media (max-width: 899px) {
    .grid {
      grid-template-columns: minmax(0, 1fr);
    }
  }
</style>
