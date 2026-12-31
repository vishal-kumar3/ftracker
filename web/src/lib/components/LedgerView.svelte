<script lang="ts">
  import { onMount, tick } from "svelte";
  import { applyDashboardFilters, DEFAULT_DASHBOARD_FILTERS, datesToMonthPreset, monthPresetToDates, resolveDateBounds } from "../analytics/dashboardFilters";
  import { monthlyBurn } from "../analytics/aggregates";
  import type { SyncTransaction } from "../api/types";
  import { catalogOptions } from "../categories";
  import { navigate } from "../router";
  import { formatInrWhole } from "../format/money";
  import { istMonthKey, monthTitle } from "../spends/istTime";
  import { groupByDay } from "../spends/spendGroups";
  import { bulkMessage, deleteSpends, restoreSpends, type BulkResult, type DeletedSpend } from "../spends/spendActions";
  import { dashboardFilters } from "../store/dashboardFilters.svelte";
  import { ledger } from "../store/ledger.svelte";
  import { shellUi } from "../store/shellUi.svelte";
  import Button from "./ds/Button.svelte";
  import Dialog from "./ds/Dialog.svelte";
  import EmptyState from "./ds/EmptyState.svelte";
  import Icon from "./ds/Icon.svelte";
  import PageHeader from "./ds/PageHeader.svelte";
  import Select from "./ds/Select.svelte";
  import Skeleton from "./ds/Skeleton.svelte";
  import BulkBar from "./spends/BulkBar.svelte";
  import CategoryQueue from "./spends/CategoryQueue.svelte";
  import FiltersDialog from "./spends/FiltersDialog.svelte";
  import SpendEditPanel from "./spends/SpendEditPanel.svelte";
  import SpendListRow from "./spends/SpendListRow.svelte";
  import { shortcutBlocked } from "./spends/keyboard";

  const PAGE_SIZE: number = 50;

  let visibleCount: number = $state(PAGE_SIZE);
  let openId: string | null = $state(null);
  let activeId: string | null = $state(null);
  let anchorId: string | null = $state(null);
  let selection: Set<string> = $state(new Set<string>());
  let queueIds: string[] | null = $state(null);
  let filtersOpen: boolean = $state(false);
  let keysOpen: boolean = $state(false);
  let searchEl: HTMLInputElement | undefined = $state();

  const filters = $derived(dashboardFilters.filters);
  let now: number = $state(Date.now());
  const filtered: SyncTransaction[] = $derived(applyDashboardFilters(ledger.activeRows, filters));
  const visible: SyncTransaction[] = $derived(filtered.slice(0, visibleCount));
  const groups = $derived(groupByDay(visible, now));
  const flatIds: string[] = $derived(visible.map((row) => row.id));
  const openRow: SyncTransaction | undefined = $derived(openId === null ? undefined : ledger.rows.get(openId));
  const selectedRows: SyncTransaction[] = $derived(ledger.activeRows.filter((row) => selection.has(row.id)));
  const pendingIds: string[] = $derived(ledger.pendingReview.map((row) => row.id));
  const hasExtraFilters: boolean = $derived(
    filters.searchQuery.trim() !== "" ||
      filters.accountIds.length > 0 ||
      filters.merchantNames.length > 0 ||
      filters.uncategorizedOnly ||
      filters.categoryFilter !== "all",
  );

  const preset: string = $derived(datesToMonthPreset(filters.dateFrom, filters.dateTo));
  const monthChoices = $derived.by(() => {
    const keys = new Set<string>([istMonthKey(now)]);
    for (const row of ledger.activeRows) keys.add(istMonthKey(row.occurredAtEpochMs));
    return [...keys].sort().reverse();
  });
  const monthOptions = $derived([
    { value: "all", label: "All dates" },
    ...monthChoices.map((key) => ({ value: key, label: monthTitle(key) })),
  ]);
  const accountOptions = $derived([
    { value: "", label: "All accounts" },
    ...ledger.activeAccounts.map((a) => ({ value: a.id, label: a.displayName })),
  ]);
  const categoryOptions = $derived([
    { value: "", label: "All categories" },
    { value: "none", label: "No category" },
    ...catalogOptions(ledger.categories).map((c) => ({ value: c.id, label: c.label })),
  ]);
  const categoryValue: string = $derived(filters.uncategorizedOnly ? "none" : filters.categoryFilter === "all" ? "" : filters.categoryFilter);
  const accountValue: string = $derived(filters.accountIds[0] ?? "");

  const bounds = $derived(resolveDateBounds(filters));
  const net: number = $derived(
    monthlyBurn(filtered, bounds.startMs ?? -Infinity, bounds.endMs ?? Infinity),
  );
  const headerSub: string = $derived.by(() => {
    const label: string = preset === "all" ? "All dates" : monthTitle(preset);
    const soFar: string = preset === istMonthKey(now) ? " so far" : "";
    return `${label}${soFar}, ${formatInrWhole(net)} net spend across ${filtered.length} ${filtered.length === 1 ? "spend" : "spends"}`;
  });

  onMount(() => {
    if (dashboardFilters.filters.dateFrom === "" && dashboardFilters.filters.dateTo === "") {
      dashboardFilters.patch(monthPresetToDates(istMonthKey(now)));
    }
    const clock: ReturnType<typeof setInterval> = setInterval(() => (now = Date.now()), 60_000);
    return () => clearInterval(clock);
  });

  $effect(() => {
    void dashboardFilters.filters;
    visibleCount = PAGE_SIZE;
  });

  $effect(() => {
    const live = new Set(ledger.activeRows.map((row) => row.id));
    if (openId !== null && !live.has(openId)) openId = null;
    const kept = new Set([...selection].filter((id) => live.has(id)));
    if (kept.size !== selection.size) selection = kept;
  });

  $effect(() => {
    if (activeId === null || !flatIds.includes(activeId)) {
      activeId = flatIds[0] ?? null;
    }
  });

  function setFilter(patch: Parameters<typeof dashboardFilters.patch>[0]): void {
    dashboardFilters.patch(patch);
  }

  /** Clears search, account, category and merchant but keeps the month shown. */
  function clearExtraFilters(): void {
    dashboardFilters.setFilters({ ...DEFAULT_DASHBOARD_FILTERS, dateFrom: filters.dateFrom, dateTo: filters.dateTo });
  }

  function pickMonth(value: string): void {
    if (value === "all") {
      setFilter({ dateFrom: "", dateTo: "" });
    } else {
      setFilter(monthPresetToDates(value));
    }
  }

  function pickCategory(value: string): void {
    if (value === "none") {
      setFilter({ uncategorizedOnly: true, categoryFilter: "all" });
    } else {
      setFilter({ uncategorizedOnly: false, categoryFilter: value === "" ? "all" : value });
    }
  }

  function openSpend(id: string): void {
    openId = id;
    activeId = id;
  }

  function move(delta: number): void {
    if (flatIds.length === 0) return;
    const index: number = activeId === null ? -1 : flatIds.indexOf(activeId);
    const next: number = Math.min(flatIds.length - 1, Math.max(0, index + delta));
    activeId = flatIds[next];
    if (openId !== null) openId = activeId;
    document.querySelector(`[data-spend-id="${activeId}"] .open`)?.scrollIntoView({ block: "nearest" });
  }

  function toggleSelect(id: string, shift: boolean): void {
    const next = new Set(selection);
    if (shift && anchorId !== null && flatIds.includes(anchorId) && flatIds.includes(id)) {
      const a: number = flatIds.indexOf(anchorId);
      const b: number = flatIds.indexOf(id);
      for (const rowId of flatIds.slice(Math.min(a, b), Math.max(a, b) + 1)) next.add(rowId);
    } else if (next.has(id)) {
      next.delete(id);
    } else {
      next.add(id);
    }
    selection = next;
    anchorId = id;
  }

  function clearSelection(): void {
    selection = new Set<string>();
    anchorId = null;
  }

  function closePanel(): void {
    openId = null;
  }

  async function deleteIds(ids: readonly string[]): Promise<void> {
    if (ids.length === 0) return;
    const { deleted, result } = await deleteSpends(ids);
    if (openId !== null && deleted.some((item) => item.id === openId)) openId = null;
    const next = new Set(selection);
    for (const item of deleted) next.delete(item.id);
    selection = next;
    if (deleted.length > 0) announceDelete(deleted, result);
    else if (result.conflicts > 0 || result.failed > 0) ledger.showToast({ message: bulkMessage("Deleted", result) ?? "Not deleted." });
  }

  function announceDelete(deleted: DeletedSpend[], result: BulkResult): void {
    const message: string =
      result.conflicts === 0 && result.failed === 0
        ? deleted.length === 1 ? "Spend deleted." : `Deleted ${deleted.length} spends.`
        : bulkMessage("Deleted", result) ?? "Deleted.";
    ledger.showToast({
      message,
      actionLabel: "Undo",
      onAction: async () => {
        const restored: BulkResult = await restoreSpends(deleted);
        ledger.showToast({
          message: restored.done === deleted.length ? "Spend restored." : `Restored ${restored.done} of ${deleted.length}. Nothing else changed.`,
        });
      },
    });
  }

  async function focusField(id: string): Promise<void> {
    await tick();
    document.getElementById(id)?.focus();
  }

  function openQueue(): void {
    if (pendingIds.length === 0) {
      ledger.showToast({ message: "No spends need a category." });
      return;
    }
    queueIds = pendingIds;
  }

  function onKey(event: KeyboardEvent): void {
    if (queueIds !== null || filtersOpen || keysOpen) return;
    if (shortcutBlocked(event)) return;
    const key: string = event.key.toLowerCase();
    const onControl: boolean = event.target instanceof HTMLElement && ["BUTTON", "A"].includes(event.target.tagName);
    switch (key) {
      case "j":
      case "arrowdown":
        event.preventDefault();
        move(1);
        break;
      case "k":
      case "arrowup":
        event.preventDefault();
        move(-1);
        break;
      case "enter":
        if (activeId !== null && !onControl) {
          event.preventDefault();
          openSpend(activeId);
        }
        break;
      case "x":
        if (activeId !== null) {
          event.preventDefault();
          toggleSelect(activeId, event.shiftKey);
        }
        break;
      case "c":
      case "m":
      case "t":
        if (selection.size > 0 && key !== "t") {
          void focusField(key === "c" ? "bulk-category" : "bulk-kind");
        } else if (activeId !== null) {
          openSpend(activeId);
          void focusField(key === "c" ? "edit-category" : key === "m" ? "edit-kind" : "edit-tags");
        }
        break;
      case "delete":
      case "backspace":
        event.preventDefault();
        void deleteIds(selection.size > 0 ? [...selection] : activeId === null ? [] : [activeId]);
        break;
      case "z":
        if (ledger.toast?.onAction) {
          const action = ledger.toast.onAction;
          ledger.dismissToast();
          action();
        }
        break;
      case "n":
        shellUi.openAddSpend();
        break;
      case "/":
        event.preventDefault();
        searchEl?.focus();
        break;
      case "f":
        filtersOpen = true;
        break;
      case "u":
        setFilter({ uncategorizedOnly: !filters.uncategorizedOnly });
        break;
      case "?":
        keysOpen = true;
        break;
      case "escape":
        if (openId !== null) closePanel();
        else if (selection.size > 0) clearSelection();
        break;
    }
  }
</script>

<svelte:window onkeydown={onKey} />

<section class="page">
  <PageHeader title="Spends" sub={headerSub}>
    {#snippet actions()}
      <div class="head-actions">
        <label class="search">
          <Icon name="search" size="sm" />
          <span class="visually-hidden">Search spends</span>
          <input
            bind:this={searchEl}
            type="search"
            placeholder="Search name, note or amount"
            value={filters.searchQuery}
            oninput={(event: Event) => setFilter({ searchQuery: (event.currentTarget as HTMLInputElement).value })}
          />
          <kbd aria-hidden="true">/</kbd>
        </label>
        <Button variant="ghost" size="m" onclick={() => navigate({ name: "month", month: preset === "all" ? null : preset })}>Month view</Button>
        {#if pendingIds.length > 0}
          <button type="button" class="needs" onclick={openQueue}>
            <Icon name="tag" size="sm" />
            {pendingIds.length} needs a category
          </button>
        {/if}
      </div>
    {/snippet}
  </PageHeader>

  <div class="filters" role="group" aria-label="Filters">
    <Select id="filter-month" label="Month" value={preset} options={monthOptions} onchange={pickMonth} />
    <Select id="filter-account" label="Account" value={accountValue} options={accountOptions} onchange={(v) => setFilter({ accountIds: v === "" ? [] : [v] })} />
    <Select id="filter-category" label="Category" value={categoryValue} options={categoryOptions} onchange={pickCategory} />
    <Button variant="secondary" size="m" icon="sliders-horizontal" onclick={() => (filtersOpen = true)}>
      All filters{hasExtraFilters ? " ·" : ""}
    </Button>
    {#if hasExtraFilters}
      <Button variant="ghost" size="m" onclick={clearExtraFilters}>Clear</Button>
    {/if}
  </div>

  <div class="workspace">
    <div class="main">
      {#if ledger.isLoading && ledger.rows.size === 0}
        <div class="skeleton-list" aria-label="Loading spends">
          {#each [0, 1, 2, 3] as n (n)}
            <Skeleton height="var(--space-48)" />
          {/each}
        </div>
      {:else if ledger.activeRows.length === 0}
        <EmptyState title="No spends yet" body="Approved spends from your phone show here. Approve spends on the phone, then refresh.">
          {#snippet actions()}
            <Button variant="secondary" size="m" onclick={() => void ledger.refresh()}>Refresh</Button>
          {/snippet}
        </EmptyState>
      {:else if filtered.length === 0}
        <EmptyState title="No matching spends" body="Nothing matches the search or filters.">
          {#snippet actions()}
            <Button variant="secondary" size="m" onclick={clearExtraFilters}>Clear filters</Button>
          {/snippet}
        </EmptyState>
      {:else}
        {#each groups as group (group.key)}
          <section class="day" aria-label={group.label}>
            <header class="day-head">
              <h3>{group.label}</h3>
              <p class="day-total">{group.netMinor < 0 ? "−" : ""}{formatInrWhole(group.netMinor)}</p>
            </header>
            <ul class="rows">
              {#each group.rows as row (row.id)}
                <SpendListRow
                  {row}
                  active={activeId === row.id}
                  open={openId === row.id}
                  checked={selection.has(row.id)}
                  onopen={() => openSpend(row.id)}
                  ontoggle={(_event: Event, shift: boolean) => toggleSelect(row.id, shift)}
                />
              {/each}
            </ul>
          </section>
        {/each}
        {#if filtered.length > visibleCount}
          <div class="more">
            <Button variant="secondary" size="m" onclick={() => (visibleCount += PAGE_SIZE)}>
              Show {Math.min(PAGE_SIZE, filtered.length - visibleCount)} more · {filtered.length - visibleCount} left
            </Button>
          </div>
        {/if}
        <p class="keys-hint">Press <kbd>?</kbd> for keyboard shortcuts.</p>
      {/if}
    </div>

    {#if openRow !== undefined}
      {#key openRow.id}
        <SpendEditPanel row={openRow} onclose={closePanel} ondelete={(row: SyncTransaction) => void deleteIds([row.id])} />
      {/key}
    {/if}
  </div>

  {#if selectedRows.length > 0}
    <BulkBar rows={selectedRows} onclear={clearSelection} onDelete={() => void deleteIds([...selection])} />
  {/if}
</section>

{#if queueIds !== null}
  <CategoryQueue ids={queueIds} onclose={() => (queueIds = null)} />
{/if}

{#if filtersOpen}
  <FiltersDialog rows={ledger.activeRows} onclose={() => (filtersOpen = false)} />
{/if}

{#if keysOpen}
  <Dialog open title="Keyboard shortcuts" onclose={() => (keysOpen = false)}>
    <dl class="keys">
      <dt><kbd>J</kbd> <kbd>K</kbd></dt><dd>Move between spends</dd>
      <dt><kbd>Enter</kbd></dt><dd>Open the spend</dd>
      <dt><kbd>X</kbd></dt><dd>Select, Shift for a range</dd>
      <dt><kbd>C</kbd> <kbd>M</kbd> <kbd>T</kbd></dt><dd>Category, kind of money, tags</dd>
      <dt><kbd>Del</kbd></dt><dd>Delete the selection or the open spend</dd>
      <dt><kbd>Z</kbd></dt><dd>Undo the last change</dd>
      <dt><kbd>/</kbd> <kbd>F</kbd> <kbd>U</kbd></dt><dd>Search, all filters, no category only</dd>
      <dt><kbd>N</kbd></dt><dd>Add a spend</dd>
      <dt><kbd>Esc</kbd></dt><dd>Close the spend or clear the selection</dd>
    </dl>
  </Dialog>
{/if}

<style>
  .page {
    display: grid;
    gap: var(--space-16);
    padding-bottom: var(--space-64);
  }

  .head-actions {
    display: flex;
    flex-wrap: wrap;
    justify-content: flex-end;
    align-items: center;
    gap: var(--space-8);
    width: min(520px, 60vw);
  }

  .search {
    display: inline-flex;
    align-items: center;
    gap: var(--space-8);
    min-height: var(--space-40);
    width: 100%;
    padding: 0 var(--space-12);
    border: 1px solid var(--v3-line-control);
    border-radius: var(--radius-full);
    background: var(--v3-surface-1);
    color: var(--v3-text-2);
  }

  .search:focus-within {
    outline: 2px solid var(--c-focus-ring);
    outline-offset: 2px;
  }

  .search input {
    flex: 1;
    min-width: 0;
    border: 0;
    background: transparent;
    color: var(--v3-text-1);
    font: var(--v3-type-body-m);
  }

  .search input:focus {
    outline: none;
  }

  .needs {
    display: inline-flex;
    align-items: center;
    gap: var(--space-8);
    min-height: var(--space-40);
    padding: 0 var(--space-16);
    border: 1px solid var(--c-status-warning);
    border-radius: var(--radius-full);
    background: var(--c-status-warning-subtle);
    color: var(--c-status-warning);
    font: var(--v3-type-label-m);
    cursor: pointer;
  }

  .filters {
    display: flex;
    flex-wrap: wrap;
    align-items: flex-end;
    gap: var(--space-12);
  }

  .workspace {
    display: flex;
    align-items: flex-start;
    min-width: 0;
  }

  .main {
    flex: 1;
    min-width: 0;
  }

  .workspace :global(.panel.docked) {
    width: min(440px, 100%);
    border-left: 1px solid var(--v3-line-soft);
  }

  .skeleton-list {
    display: grid;
    gap: var(--space-8);
  }

  .day {
    margin-bottom: var(--space-16);
  }

  .day-head {
    display: flex;
    align-items: baseline;
    justify-content: space-between;
    padding: var(--space-8) var(--space-8);
  }

  .day-head h3 {
    margin: 0;
    color: var(--v3-text-2);
    font: var(--v3-type-label-m);
  }

  .day-total {
    margin: 0;
    color: var(--v3-text-2);
    font: var(--v3-type-label-m);
    font-variant-numeric: tabular-nums;
  }

  .rows {
    margin: 0;
    padding: 0;
    list-style: none;
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-lg);
    background: var(--v3-surface-1);
    overflow: hidden;
  }

  .more {
    display: flex;
    justify-content: center;
  }

  .keys-hint {
    margin: 0;
    color: var(--v3-text-3);
    font: var(--v3-type-body-s);
    text-align: center;
  }

  .keys {
    display: grid;
    grid-template-columns: auto minmax(0, 1fr);
    gap: var(--space-8) var(--space-16);
    margin: 0;
    font: var(--v3-type-body-m);
  }

  .keys dt {
    white-space: nowrap;
  }

  .keys dd {
    margin: 0;
    color: var(--v3-text-2);
  }

  kbd {
    display: inline-grid;
    place-items: center;
    min-width: var(--space-24);
    height: var(--space-24);
    padding: 0 var(--space-4);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-xs);
    background: var(--v3-surface-2);
    color: var(--v3-text-2);
    font: var(--v3-type-label-s);
  }

  .visually-hidden {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip: rect(0 0 0 0);
  }

  @media (max-width: 899px) {
    .workspace :global(.panel.docked) {
      position: fixed;
      top: 0;
      right: 0;
      bottom: 0;
      left: 0;
      z-index: 61;
      width: auto;
      height: auto;
      overflow: hidden;
    }
  }
</style>
