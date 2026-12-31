<script lang="ts">
  import { onMount } from "svelte";
  import { loadBudgets, totalBudgetMinor } from "../budgets/categoryBudgets";
  import { categoryVisual } from "./ds/logic";
  import EmptyState from "./ds/EmptyState.svelte";
  import Icon from "./ds/Icon.svelte";
  import type { IconName } from "./ds/icons";
  import PageHeader from "./ds/PageHeader.svelte";
  import ProgressBar, { type ProgressTone } from "./ds/ProgressBar.svelte";
  import Skeleton from "./ds/Skeleton.svelte";
  import SpendRow from "./ds/SpendRow.svelte";
  import Button from "./ds/Button.svelte";
  import { labelCategory } from "../categories";
  import { formatInrMajor, formatInrWhole } from "../format/money";
  import {
    daysUntilDue,
    greetingFor,
    homeDues,
    homeMonth,
    homeWhatChanged,
    istDateParts,
    istDayMonth,
    istYearMonthValue,
    previousMonthNameOf,
    spendSinceMinor,
  } from "../analytics/homeSummary";
  import type { Insight } from "../analytics/insightStrip";
  import { hrefFor, navigate } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import type { DueTimelineItem } from "../analytics/dueTimeline";
  import type { SyncAccount, SyncTransaction } from "../api/types";

  const CARD_TONES: readonly string[] = ["ink", "plum", "ember", "teal", "paper"];

  let nowMs: number = $state(Date.now());
  let budgets = $state(loadBudgets());

  onMount(() => {
    nowMs = Date.now();
    budgets = loadBudgets();
  });

  const isEmptyInstall: boolean = $derived(
    ledger.lastSyncedAtEpochMs !== null && ledger.activeRows.length === 0 && ledger.activeAccounts.length === 0,
  );
  const isFirstLoad: boolean = $derived(ledger.lastSyncedAtEpochMs === null && ledger.session !== null);

  const dues = $derived(homeDues(ledger.activeStatements, ledger.activeAccounts, nowMs));
  const month = $derived(homeMonth(ledger.activeRows, budgets, nowMs));
  const changed = $derived(
    homeWhatChanged(
      { rows: ledger.activeRows, budgets, statements: ledger.activeStatements, accounts: ledger.activeAccounts },
      nowMs,
    ),
  );
  const today = $derived(istDateParts(nowMs));
  const budgetTotal: number = $derived(totalBudgetMinor(budgets));
  const maxBar: number = $derived(Math.max(1, ...month.bars.map((bar) => bar.spentMinor)));

  const subtitle: string = $derived(
    dues.cardCount === 0
      ? "Nothing due on your cards"
      : `${formatInrWhole(dues.totalOutstandingMinor)} due on ${dues.cardCount} ${dues.cardCount === 1 ? "card" : "cards"}`,
  );

  function categoryName(categoryId: string | null): string {
    if (categoryId === null) return "No category";
    return labelCategory(categoryId, ledger.categories);
  }

  function dueText(item: DueTimelineItem): string {
    const dueMs: number = item.statement.dueDateEpochMs;
    const left: number = daysUntilDue(dueMs, nowMs);
    const due = istDateParts(dueMs);
    const date: string = `${due.weekday} ${due.day} ${due.monthName}`;
    if (left < 0) return `Overdue, was due ${date}`;
    if (left === 0) return `Due today, ${date}`;
    return `Due ${date}, ${left} ${left === 1 ? "day" : "days"} left`;
  }

  function accountLabel(account: SyncAccount | null): string {
    return account?.displayName ?? "Card";
  }

  function cardTone(index: number): string {
    return CARD_TONES[index % CARD_TONES.length];
  }

  async function markPaid(statementId: string, label: string): Promise<void> {
    await ledger.markStatementPaid(statementId);
    ledger.showToast({
      message: `Marked paid: ${label}. This records it here; it does not pay the bank.`,
      actionLabel: "Undo",
      onAction: () => void ledger.reopenStatement(statementId),
    });
  }

  type NeedsRow = { key: string; icon: IconName; title: string; sub: string; amountMinor: number | null; href: string };

  const needs: NeedsRow[] = $derived.by(() => {
    const rows: NeedsRow[] = [];
    const pending: SyncTransaction[] = ledger.pendingReview;
    const latest: SyncTransaction | undefined = pending[0];
    if (latest !== undefined) {
      rows.push({
        key: "uncategorised",
        icon: "tag",
        title: `${pending.length} ${pending.length === 1 ? "spend needs" : "spends need"} a category`,
        sub: `${latest.merchantName ?? "Spend"}, ${istDayMonth(latest.occurredAtEpochMs)}`,
        amountMinor: latest.amountMinor,
        href: hrefFor({ name: "ledger" }),
      });
    }
    for (const item of dues.others) {
      rows.push({
        key: item.statement.id,
        icon: "calendar",
        title: `${accountLabel(item.account)}, due ${istDayMonth(item.statement.dueDateEpochMs)}`,
        sub:
          item.statement.paidMinor > 0
            ? `${formatInrWhole(item.statement.paidMinor)} paid of ${formatInrWhole(item.statement.totalDueMinor)}`
            : `${formatInrWhole(item.statement.totalDueMinor)} bill`,
        amountMinor: item.outstandingMinor,
        href: hrefFor({ name: "card", accountId: item.statement.accountId }),
      });
    }
    for (const account of ledger.needsApprovalAccounts) {
      rows.push({
        key: `approve-${account.id}`,
        icon: "credit-card",
        title: `New card found: ${account.displayName}`,
        sub: "Approve it to see its bills",
        amountMinor: null,
        href: hrefFor({ name: "card", accountId: account.id }),
      });
    }
    return rows;
  });

  function merchantOf(insight: Insight): string {
    const row: SyncTransaction | undefined = insight.rowIds.map((id) => ledger.rows.get(id)).find((r) => r !== undefined);
    return row?.merchantName ?? insight.merchantKey ?? "A merchant";
  }

  function insightRow(insight: Insight): { icon: IconName; title: string; sub: string } {
    switch (insight.kind) {
      case "change": {
        const up: boolean = insight.amountMinor >= 0;
        return {
          icon: "arrow-left-right",
          title: `Spending is ${formatInrWhole(Math.abs(insight.amountMinor))} ${up ? "up" : "down"} on last month`,
          sub: `Same days of ${previousMonthNameOf(nowMs)}`,
        };
      }
      case "one_off":
        return {
          icon: "sparkles",
          title: `${merchantOf(insight)} added ${formatInrWhole(insight.amountMinor)}`,
          sub: "One big payment, kept apart",
        };
      case "budget_pace": {
        const cap: number = insight.capMinor ?? 0;
        const name: string = categoryName(insight.subjectId ?? null);
        return {
          icon: "target",
          title:
            insight.amountMinor > cap
              ? `${name} is ${formatInrWhole(insight.amountMinor - cap)} over budget`
              : `${name} is ahead of pace`,
          sub: `${formatInrWhole(insight.amountMinor)} of ${formatInrWhole(cap)} so far`,
        };
      }
      case "card_due":
        return {
          icon: "credit-card",
          title: `${ledger.accountName(insight.subjectId ?? null) ?? "Card"} bill ${formatInrWhole(insight.amountMinor)}`,
          sub: `${insight.isOverdue ? "Overdue, was due" : "Due"} ${istDayMonth(insight.dateMs)}`,
        };
      case "recurring":
        return {
          icon: "refresh-cw",
          title: `${merchantOf(insight)} comes ${insight.cadenceDays >= 25 ? "every month" : "regularly"}`,
          sub: `About ${formatInrWhole(insight.amountMinor)}, next around ${istDayMonth(insight.dateMs)}`,
        };
      case "new_habit":
        return {
          icon: "sparkles",
          title: `New regular spend: ${merchantOf(insight)}`,
          sub: `${insight.count} payments, ${formatInrWhole(insight.amountMinor)}`,
        };
    }
  }

  const changedRows = $derived(
    changed.insights
      .filter((insight: Insight) => insight.kind !== "card_due")
      .slice(0, 3)
      .map(insightRow),
  );

  const billMonth: string = $derived(
    dues.hero === null
      ? today.monthName
      : istDateParts(dues.hero.statement.statementDateEpochMs ?? dues.hero.statement.dueDateEpochMs).monthName,
  );

  const heroFine: string = $derived.by(() => {
    const hero: DueTimelineItem | null = dues.hero;
    if (hero === null) return "";
    const statement = hero.statement;
    const parts: string[] = [];
    if (statement.minimumDueMinor !== null) parts.push(`Minimum ${formatInrMajor(statement.minimumDueMinor)}.`);
    parts.push(statement.paidMinor > 0 ? `${formatInrWhole(statement.paidMinor)} paid so far.` : "Nothing paid yet.");
    if (statement.statementDateEpochMs !== null) {
      const since: number = spendSinceMinor(ledger.activeRows, statement.accountId, statement.statementDateEpochMs);
      if (since > 0) parts.push(`${formatInrWhole(since)} new since the bill.`);
    }
    return parts.join(" ");
  });

  const budgetSentence: string | null = $derived.by(() => {
    if (budgetTotal <= 0) return null;
    const diff: number = month.totalMinor - budgetTotal;
    return diff > 0
      ? `${formatInrWhole(diff)} over your ${formatInrWhole(budgetTotal)} budget.`
      : `${formatInrWhole(-diff)} left of your ${formatInrWhole(budgetTotal)} budget.`;
  });

  const compareSentence: string | null = $derived.by(() => {
    if (changed.deltaMinor === 0) return null;
    const prev: string = previousMonthNameOf(nowMs);
    return `${formatInrWhole(Math.abs(changed.deltaMinor))} ${changed.deltaMinor > 0 ? "more" : "less"} than the same ${today.day} days of ${prev}.`;
  });

  function barTone(spent: number, cap: number | null): ProgressTone {
    return cap !== null && spent > cap ? "over" : "neutral";
  }

  function barLabel(categoryId: string | null): string {
    return categoryId === null ? "No category" : categoryName(categoryId);
  }

  const recent: SyncTransaction[] = $derived(ledger.activeRows.slice(0, 5));

  function recentSub(row: SyncTransaction): string {
    const account: string = ledger.accountName(row.accountId) ?? "Cash";
    return `${istDayMonth(row.occurredAtEpochMs, true)}, ${categoryName(row.categoryId)}, ${account}`;
  }

  const heroAccount = $derived(dues.hero?.account ?? null);
  const cardTiles: SyncAccount[] = $derived(
    ledger.approvedAccounts.filter((account) => account.kind !== "BANK").slice(0, 5),
  );
</script>

<PageHeader title={greetingFor(nowMs)} sub={isFirstLoad ? "Connecting to your phone…" : subtitle} />

{#if isFirstLoad}
  <div class="grid" aria-busy="true" aria-label="Loading your spends">
    <div class="col">
      <Skeleton height="320px" radius="var(--radius-xl)" />
      <Skeleton height="260px" radius="var(--radius-xl)" />
    </div>
    <div class="col">
      <Skeleton height="200px" radius="var(--radius-xl)" />
      <Skeleton height="300px" radius="var(--radius-xl)" />
    </div>
  </div>
{:else if isEmptyInstall}
  <div class="panel empty-panel">
    <EmptyState title="Your spends will show up here" body="This dashboard counts spends you have approved. Anything still waiting is in Inbox until you approve it.">
      {#snippet actions()}
        <Button variant="secondary" size="m" onclick={() => navigate({ name: "import" })}>Import a statement</Button>
        <Button variant="ghost" size="m" onclick={() => void ledger.refresh()}>Refresh</Button>
      {/snippet}
    </EmptyState>
  </div>
{:else}
  <div class="grid">
    <div class="col">
      <section class="panel hero" aria-labelledby="hero-title">
        <h2 id="hero-title" class="sr-only">Next card bill</h2>
        {#if cardTiles.length > 0}
          <ul class="deck" aria-label="Your cards">
            {#each cardTiles as account, index (account.id)}
              <li class="tile {cardTone(index)}" class:current={account.id === heroAccount?.id}>
                <span class="tile-name">{account.displayName}</span>
                <span class="tile-digits">{account.lastDigits ? `•••• ${account.lastDigits}` : ""}</span>
              </li>
            {/each}
          </ul>
        {/if}

        {#if dues.hero !== null && heroAccount !== null}
          {@const hero = dues.hero}
          <div class="hero-body">
            <div class="hero-text">
              <p class="kicker">{heroAccount.displayName}, {billMonth} bill</p>
              <p class="amount">{formatInrWhole(hero.outstandingMinor)}</p>
              <p class="due">{dueText(hero)}</p>
              <p class="fine">{heroFine}</p>
            </div>
            <div class="hero-actions">
              <Button variant="primary" size="l" onclick={() => void markPaid(hero.statement.id, `${accountLabel(hero.account)} bill`)}>
                I've paid this bill
              </Button>
              <a class="link" href={hrefFor({ name: "card", accountId: hero.statement.accountId })}>Open card</a>
              <p class="fine centered">Records the payment here. It does not pay the bank.</p>
            </div>
          </div>
        {:else}
          <div class="hero-body">
            <div class="hero-text">
              <p class="kicker">No card bill due</p>
              <p class="due">Every bill you have is paid or not yet due.</p>
            </div>
          </div>
        {/if}
      </section>

      <section class="panel month" aria-labelledby="month-title">
        <div class="section-head">
          <h2 id="month-title">{today.monthName} so far, {formatInrWhole(month.totalMinor)}</h2>
          <a class="link" href={hrefFor({ name: "month", month: istYearMonthValue(nowMs) })}>Open month</a>
        </div>
        {#if budgetSentence || compareSentence}
          <p class="sub">{[budgetSentence, compareSentence].filter(Boolean).join(" ")}</p>
        {/if}
        {#if month.bars.length === 0}
          <p class="fine">No spends this month yet.</p>
        {:else}
          <ul class="bars" aria-label="Spend by category">
            {#each month.bars as bar (bar.categoryId ?? "none")}
              {@const tone = barTone(bar.spentMinor, bar.capMinor)}
              {@const visual = categoryVisual(bar.categoryId)}
              <li>
                <span class="bar-icon" style:color={visual.fg} aria-hidden="true"><Icon name={visual.icon} size="xs" /></span>
                <span class="bar-name">
                  {barLabel(bar.categoryId)}
                  {#if tone === "over"}<span class="over-note">over</span>{/if}
                </span>
                <span class="bar-track">
                  <ProgressBar percent={(bar.spentMinor / maxBar) * 100} label={barLabel(bar.categoryId)} {tone} />
                </span>
                <span class="bar-amount">{formatInrWhole(bar.spentMinor)}</span>
              </li>
            {/each}
          </ul>
          {#if month.moreCount > 0 || month.refundsMinor > 0}
            <p class="fine">
              {#if month.moreCount > 0}{month.moreCount} more {month.moreCount === 1 ? "category" : "categories"}, {formatInrWhole(month.moreMinor)}.{/if}
              {#if month.refundsMinor > 0} Refunds −{formatInrWhole(month.refundsMinor)}.{/if}
            </p>
          {/if}
        {/if}
      </section>
    </div>

    <div class="col">
      <section class="panel" aria-labelledby="needs-title">
        <h2 id="needs-title" class="block-title">Needs you</h2>
        {#if needs.length === 0}
          <p class="fine">Nothing needs you right now.</p>
        {:else}
          <ul class="list">
            {#each needs as row (row.key)}
              <li>
                <a class="line" href={row.href}>
                  <Icon name={row.icon} size="sm" />
                  <span class="line-text">
                    <span class="line-title">{row.title}</span>
                    <span class="line-sub">{row.sub}</span>
                  </span>
                  {#if row.amountMinor !== null}<span class="line-amount">{formatInrWhole(row.amountMinor)}</span>{/if}
                  <Icon name="chevron-right" size="xs" />
                </a>
              </li>
            {/each}
          </ul>
        {/if}
      </section>

      <section class="panel" aria-labelledby="changed-title">
        <h2 id="changed-title" class="block-title">What changed</h2>
        {#if changedRows.length === 0}
          <p class="fine">Nothing stands out this month.</p>
        {:else}
          <ul class="list">
            {#each changedRows as row, index (index)}
              <li class="line static">
                <Icon name={row.icon} size="sm" />
                <span class="line-text">
                  <span class="line-title">{row.title}</span>
                  <span class="line-sub">{row.sub}</span>
                </span>
              </li>
            {/each}
          </ul>
        {/if}
      </section>

      <section class="panel" aria-labelledby="recent-title">
        <div class="section-head">
          <h2 id="recent-title" class="block-title">Recent spends</h2>
          <a class="link" href={hrefFor({ name: "ledger" })}>See all in Spends</a>
        </div>
        {#if recent.length === 0}
          <p class="fine">No approved spends yet.</p>
        {:else}
          <ul class="list rows">
            {#each recent as row (row.id)}
              <li>
                <SpendRow
                  merchant={row.merchantName ?? "Spend"}
                  sub={recentSub(row)}
                  categoryId={row.categoryId}
                  amountMinor={row.amountMinor}
                  flow={row.type === "CREDIT" ? "in" : "out"}
                  onopen={() => navigate({ name: "ledger" })}
                />
              </li>
            {/each}
          </ul>
        {/if}
      </section>
    </div>
  </div>
{/if}

<style>
  .grid {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(280px, 360px);
    gap: var(--space-24);
    align-items: start;
    margin-top: var(--space-24);
  }

  .col {
    display: grid;
    gap: var(--space-24);
    min-width: 0;
  }

  .panel {
    display: grid;
    gap: var(--space-16);
    min-width: 0;
    padding: var(--space-20) var(--space-24);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-xl);
    background: var(--v3-surface-1);
    color: var(--v3-text-1);
  }

  .empty-panel {
    margin-top: var(--space-24);
  }

  .hero {
    padding: var(--space-24);
  }

  .deck {
    display: flex;
    gap: var(--space-12);
    margin: 0;
    padding: 0;
    list-style: none;
    overflow-x: auto;
  }

  .tile {
    display: grid;
    align-content: space-between;
    flex: none;
    width: 140px;
    height: 88px;
    padding: var(--space-12);
    border-radius: var(--radius-md);
    color: var(--v3-on-card-1);
    font: var(--v3-type-label-s);
  }

  .tile.current {
    outline: 2px solid var(--v3-text-1);
    outline-offset: 2px;
  }

  .tile.ink { background: var(--v3-card-ink); }
  .tile.plum { background: var(--v3-card-plum); }
  .tile.ember { background: var(--v3-card-ember); }
  .tile.teal { background: var(--v3-card-teal); }
  .tile.paper { background: var(--v3-card-paper); color: var(--v3-on-card-ink); }

  .tile-digits {
    opacity: 0.85;
    font-variant-numeric: tabular-nums;
  }

  .hero-body {
    display: flex;
    flex-wrap: wrap;
    justify-content: space-between;
    align-items: flex-end;
    gap: var(--space-24);
  }

  .hero-text {
    display: grid;
    gap: var(--space-4);
    min-width: 0;
  }

  .kicker,
  .due,
  .fine,
  .sub {
    margin: 0;
  }

  .kicker {
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }

  .amount {
    margin: var(--space-4) 0;
    font: var(--v3-type-amount-hero);
    letter-spacing: var(--v3-track-amount-hero);
    font-variant-numeric: tabular-nums;
  }

  .due {
    font: var(--v3-type-body-l);
    letter-spacing: var(--v3-track-body-l);
  }

  .fine {
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
  }

  .fine.centered {
    text-align: center;
  }

  .sub {
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }

  .hero-actions {
    display: grid;
    justify-items: center;
    gap: var(--space-8);
    min-width: 200px;
  }

  .hero-actions :global(.btn) {
    width: 100%;
  }

  .section-head {
    display: flex;
    align-items: baseline;
    justify-content: space-between;
    gap: var(--space-12);
  }

  h2 {
    margin: 0;
    color: var(--v3-text-1);
    font: var(--v3-type-title-m);
    letter-spacing: var(--v3-track-title-m);
  }

  .block-title {
    font: var(--v3-type-label-l);
    letter-spacing: var(--v3-track-body-l);
  }

  .link {
    color: var(--v3-text-1);
    font: var(--v3-type-label-m);
    text-decoration: underline;
  }

  .link:focus-visible,
  .line:focus-visible {
    outline: 2px solid var(--c-focus-ring);
    outline-offset: 2px;
  }

  .bars {
    display: grid;
    gap: var(--space-12);
    margin: 0;
    padding: 0;
    list-style: none;
  }

  .bars li {
    display: grid;
    grid-template-columns: var(--space-24) minmax(96px, 150px) minmax(0, 1fr) auto;
    gap: var(--space-12);
    align-items: center;
    font: var(--v3-type-body-m);
  }

  .bar-name {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .over-note {
    margin-left: var(--space-4);
    color: var(--v3-state-over);
    font: var(--v3-type-label-s);
  }

  .bar-amount {
    font-variant-numeric: tabular-nums;
    text-align: right;
  }

  .list {
    display: grid;
    gap: var(--space-4);
    margin: 0;
    padding: 0;
    list-style: none;
  }

  .list.rows {
    gap: 0;
    margin: 0 calc(var(--space-16) * -1);
  }

  .line {
    display: grid;
    grid-template-columns: auto minmax(0, 1fr) auto auto;
    align-items: center;
    gap: var(--space-12);
    min-height: var(--space-48);
    padding: var(--space-8) var(--space-8);
    border-radius: var(--radius-md);
    color: inherit;
    text-decoration: none;
  }

  a.line:hover {
    background: var(--v3-surface-2);
  }

  .line.static {
    grid-template-columns: auto minmax(0, 1fr);
  }

  .line-text {
    display: grid;
    min-width: 0;
    gap: var(--space-2);
  }

  .line-title {
    font: var(--v3-type-body-l);
    letter-spacing: var(--v3-track-body-l);
  }

  .line-sub {
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
  }

  .line-amount {
    font: var(--v3-type-amount-m);
    letter-spacing: var(--v3-track-amount-m);
    font-variant-numeric: tabular-nums;
  }

  .sr-only {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip: rect(0 0 0 0);
    white-space: nowrap;
  }

  @media (max-width: 1099px) {
    .grid {
      grid-template-columns: minmax(0, 1fr);
    }
  }
</style>
