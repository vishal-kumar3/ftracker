<script lang="ts">
  import { budgetableCatalog, type CategoryBudget } from "../budgets/categoryBudgets";
  import { labelCategory } from "../categories";
  import { formatInrWhole } from "../format/money";
  import { budgetPageFor, usualSpendMinor, type BudgetRow } from "../organise/budgetRows";
  import { describeError, ledger } from "../store/ledger.svelte";
  import { organise } from "../store/organise.svelte";
  import BudgetBar from "./ds/BudgetBar.svelte";
  import Button from "./ds/Button.svelte";
  import EmptyState from "./ds/EmptyState.svelte";
  import Field from "./ds/Field.svelte";
  import PageHeader from "./ds/PageHeader.svelte";
  import SidePanel from "./ds/SidePanel.svelte";

  const BUDGET_MAX_MINOR: number = 100_000_000_00;

  let editing: boolean = $state(false);
  let draft: Record<string, string> = $state({});
  let draftError: Record<string, string> = $state({});
  let formError: string | null = $state(null);
  let saving: boolean = $state(false);

  const options = $derived(budgetableCatalog(ledger.categories));
  const page = $derived(budgetPageFor(organise.budgets, ledger.activeRows, new Date()));
  const budgetedRows: BudgetRow[] = $derived(page.rows.filter((row) => row.capMinor !== null));
  const unbudgetedRows: BudgetRow[] = $derived(page.rows.filter((row) => row.capMinor === null));
  const session = $derived(ledger.session);
  const usual: Map<string, number> = $derived(usualSpendMinor(ledger.activeRows, Date.now()));

  const summary: string = $derived(
    page.budgetedCapMinor === 0
      ? "No budgets yet. Set one for each category you want to keep an eye on."
      : `${formatInrWhole(page.spentOnBudgetedMinor)} of ${formatInrWhole(page.budgetedCapMinor)} used across ${budgetedRows.length} budgeted ${budgetedRows.length === 1 ? "category" : "categories"} this month.`,
  );

  function openEditor(): void {
    const current: Map<string, number> = new Map(organise.budgets.map((row) => [row.categoryId, row.amountMinor]));
    draft = Object.fromEntries(
      options.map((row) => {
        const minor: number | undefined = current.get(row.id);
        return [row.id, minor === undefined ? "" : String(minor / 100)];
      }),
    );
    draftError = {};
    formError = null;
    editing = true;
  }

  /** Blank rows mean no budget. Anything else must be a rupee amount above zero. */
  function parseDraft(): CategoryBudget[] | null {
    const errors: Record<string, string> = {};
    const next: CategoryBudget[] = [];
    for (const row of options) {
      const raw: string = (draft[row.id] ?? "").trim();
      if (raw === "") continue;
      const rupees: number = Number(raw);
      const minor: number = Math.round(rupees * 100);
      if (!Number.isFinite(rupees) || minor <= 0 || minor > BUDGET_MAX_MINOR) {
        errors[row.id] = "Enter an amount above ₹0.";
        continue;
      }
      next.push({ categoryId: row.id, amountMinor: minor });
    }
    draftError = errors;
    return Object.keys(errors).length === 0 ? next : null;
  }

  async function saveDraft(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    if (session === null || saving) return;
    const next: CategoryBudget[] | null = parseDraft();
    if (next === null) return;
    const previous: CategoryBudget[] = organise.budgets;
    saving = true;
    formError = null;
    try {
      await organise.setBudgets(session, next.sort((a, b) => a.categoryId.localeCompare(b.categoryId)));
      editing = false;
      ledger.showToast({
        message: "Budgets saved",
        actionLabel: "Undo",
        onAction: () => void restoreBudgets(previous),
      });
    } catch (error) {
      formError = describeError(error);
    } finally {
      saving = false;
    }
  }

  async function restoreBudgets(previous: CategoryBudget[]): Promise<void> {
    if (session === null) return;
    try {
      await organise.setBudgets(session, previous);
      ledger.showToast({ message: "Budgets put back" });
    } catch (error) {
      ledger.showToast({ message: describeError(error) });
    }
  }

  async function removeBudget(categoryId: string): Promise<void> {
    if (session === null) return;
    const previous: CategoryBudget[] = organise.budgets;
    try {
      await organise.setBudgets(
        session,
        previous.filter((row) => row.categoryId !== categoryId),
      );
      ledger.showToast({
        message: `${labelCategory(categoryId, ledger.categories)} budget removed`,
        actionLabel: "Undo",
        onAction: () => void restoreBudgets(previous),
      });
    } catch (error) {
      ledger.showToast({ message: describeError(error) });
    }
  }
</script>

<PageHeader
  title="Budgets"
  sub={session === null
    ? "Connect Sync Mode to change budgets. Shown from your last sync."
    : "Saved on your phone, so it works there too."}
>
  {#snippet actions()}
    <Button variant="secondary" size="m" icon="pencil" disabled={session === null} onclick={openEditor}>
      Edit budgets
    </Button>
  {/snippet}
</PageHeader>

{#if organise.syncError}
  <p class="notice" role="status">Could not refresh budgets from the phone: {organise.syncError}</p>
{/if}

<p class="takeaway">{summary}</p>

{#if organise.budgets.length === 0}
  <EmptyState
    title="No budgets yet"
    body="A monthly cap per category shows how much is left and warns before you go over."
  >
    {#snippet actions()}
      <Button variant="primary" size="m" disabled={session === null} onclick={openEditor}>Set budgets</Button>
    {/snippet}
  </EmptyState>
{:else}
  <ul class="grid" aria-label="Budgeted categories">
    {#each budgetedRows as row (row.categoryId)}
      <li class="cell">
        <BudgetBar
          categoryId={row.categoryId}
          label={labelCategory(row.categoryId, ledger.categories)}
          spentMinor={row.spentMinor}
          capMinor={row.capMinor ?? 0}
          caption="this month"
        />
        <div class="cell-actions">
          <button
            type="button"
            class="link"
            disabled={session === null}
            onclick={() => void removeBudget(row.categoryId)}
          >
            Remove budget
          </button>
        </div>
      </li>
    {/each}
  </ul>
{/if}

{#if unbudgetedRows.length > 0}
  <section class="unbudgeted" aria-labelledby="unbudgeted-title">
    <h2 id="unbudgeted-title" class="label">No budget</h2>
    <ul class="panel">
      {#each unbudgetedRows as row (row.categoryId)}
        <li>
          <span>{labelCategory(row.categoryId, ledger.categories)}</span>
          <span class="tabular">{formatInrWhole(row.spentMinor)} this month</span>
        </li>
      {/each}
    </ul>
  </section>
{/if}

<SidePanel open={editing} title="Edit budgets" onclose={() => (editing = false)}>
  <form id="budgets-form" class="form" onsubmit={saveDraft} novalidate>
    <p class="hint">Leave a category empty for no budget. Amounts are monthly, in rupees.</p>
    {#each options as option (option.id)}
      <Field
        id={`budget-${option.id}`}
        label={option.label}
        prefix="₹"
        inputmode="decimal"
        placeholder="No budget"
        helper={usual.has(option.id) ? `Usually ${formatInrWhole(usual.get(option.id) ?? 0)} a month` : undefined}
        bind:value={draft[option.id]}
        error={draftError[option.id]}
        disabled={saving}
      />
    {/each}
    {#if formError}<p class="error" role="alert">{formError}</p>{/if}
  </form>
  {#snippet footer()}
    <Button variant="secondary" size="m" onclick={() => (editing = false)}>Cancel</Button>
    <Button variant="primary" size="m" type="submit" loading={saving} form="budgets-form">Save budgets</Button>
  {/snippet}
</SidePanel>

<style>
  .notice,
  .hint {
    margin: 0 0 var(--space-16);
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
  }

  .takeaway {
    margin: var(--space-16) 0 var(--space-24);
    color: var(--v3-text-1);
    font: var(--v3-type-body-m);
  }

  .grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(16rem, 1fr));
    gap: var(--space-16);
    margin: 0;
    padding: 0;
    list-style: none;
  }

  .cell {
    display: grid;
    gap: var(--space-4);
  }

  .cell-actions {
    display: flex;
    justify-content: flex-end;
  }

  .link {
    padding: var(--space-4) var(--space-8);
    border: 0;
    background: none;
    color: var(--v3-text-2);
    font: var(--v3-type-label-m);
    text-decoration: underline;
    cursor: pointer;
  }

  .link:disabled {
    cursor: default;
    opacity: 0.5;
  }

  .unbudgeted {
    margin-top: var(--space-24);
  }

  .label {
    margin: 0 0 var(--space-8);
    color: var(--v3-text-2);
    font: var(--v3-type-label-m);
  }

  .panel {
    margin: 0;
    padding: 0 var(--space-16);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-xl);
    background: var(--v3-surface-1);
    color: var(--v3-text-1);
    list-style: none;
  }

  .unbudgeted li {
    display: flex;
    justify-content: space-between;
    gap: var(--space-16);
    min-height: var(--space-48);
    align-items: center;
    border-bottom: 1px solid var(--v3-line-soft);
  }

  .unbudgeted li:last-child {
    border-bottom: 0;
  }

  .form {
    display: grid;
    gap: var(--space-16);
  }

  .error {
    margin: 0;
    color: var(--v3-state-over);
    font: var(--v3-type-body-m);
  }
</style>
