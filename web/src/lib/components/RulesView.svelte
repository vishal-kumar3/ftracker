<script lang="ts">
  import { catalogOptions, labelCategory } from "../categories";
  import { ruleTextError, payeeIdOfRule } from "../organise/ruleEdits";
  import { paginate } from "../ui/paginate";
  import type { MerchantRule } from "../rules/merchantRules";
  import { describeError, ledger } from "../store/ledger.svelte";
  import { organise } from "../store/organise.svelte";
  import { hrefFor } from "../router";
  import Button from "./ds/Button.svelte";
  import EmptyState from "./ds/EmptyState.svelte";
  import Field from "./ds/Field.svelte";
  import PageHeader from "./ds/PageHeader.svelte";
  import Select from "./ds/Select.svelte";
  import SidePanel from "./ds/SidePanel.svelte";
  import PaginationBar from "./PaginationBar.svelte";

  const PAGE_SIZE: number = 20;

  type Panel = { mode: "new" } | { mode: "edit"; rule: MerchantRule };

  let panel: Panel | null = $state(null);
  let merchantContains: string = $state("");
  let categoryId: string = $state("");
  let containsError: string | null = $state(null);
  let formError: string | null = $state(null);
  let saving: boolean = $state(false);
  let page: number = $state(1);

  const session = $derived(ledger.session);
  const categoryOptions = $derived(
    catalogOptions(ledger.categories).map((row) => ({ value: row.id, label: row.label })),
  );
  const paged = $derived(paginate(organise.rules, page, PAGE_SIZE));
  const editingPayeeRule: boolean = $derived(isEditingPayeeRule());

  function isEditingPayeeRule(): boolean {
    return panel?.mode === "edit" && payeeIdOfRule(panel.rule) !== null;
  }

  function payeeNameOf(rule: MerchantRule): string {
    const id: string | null = payeeIdOfRule(rule);
    return ledger.counterparties.find((row) => row.id === id)?.displayName ?? "a merchant";
  }

  function openNew(): void {
    panel = { mode: "new" };
    merchantContains = "";
    categoryId = categoryOptions[0]?.value ?? "dining";
    containsError = null;
    formError = null;
  }

  function openEdit(rule: MerchantRule): void {
    panel = { mode: "edit", rule };
    merchantContains = rule.merchantContains;
    categoryId = rule.categoryId;
    containsError = null;
    formError = null;
  }

  async function saveRule(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    if (session === null || saving || panel === null) return;
    const current: MerchantRule[] = organise.rules;
    let next: MerchantRule[];
    if (panel.mode === "new") {
      containsError = ruleTextError(merchantContains);
      if (containsError !== null) return;
      next = [{ id: crypto.randomUUID(), merchantContains: merchantContains.trim(), categoryId }, ...current];
    } else {
      const target: MerchantRule = panel.rule;
      if (!editingPayeeRule) {
        containsError = ruleTextError(merchantContains);
        if (containsError !== null) return;
      }
      next = current.map((row) =>
        row.id === target.id
          ? {
              ...row,
              merchantContains: editingPayeeRule ? row.merchantContains : merchantContains.trim(),
              categoryId,
            }
          : row,
      );
    }
    saving = true;
    formError = null;
    try {
      await organise.setRules(session, next);
      panel = null;
    } catch (error) {
      formError = describeError(error);
    } finally {
      saving = false;
    }
  }

  async function removeRule(rule: MerchantRule): Promise<void> {
    if (session === null) return;
    const index: number = organise.rules.findIndex((row) => row.id === rule.id);
    try {
      await organise.setRules(
        session,
        organise.rules.filter((row) => row.id !== rule.id),
      );
      ledger.showToast({
        message: "Rule removed",
        actionLabel: "Undo",
        onAction: () => void restoreRule(rule, index),
      });
    } catch (error) {
      ledger.showToast({ message: describeError(error) });
    }
  }

  async function restoreRule(rule: MerchantRule, index: number): Promise<void> {
    if (session === null) return;
    const next: MerchantRule[] = [...organise.rules];
    next.splice(Math.min(index, next.length), 0, rule);
    try {
      await organise.setRules(session, next);
    } catch (error) {
      ledger.showToast({ message: describeError(error) });
    }
  }
</script>

<PageHeader
  title="Rules"
  sub="Merchant rules set the category for new spends whose merchant contains the text. A merchant's own rule lives on its page."
>
  {#snippet actions()}
    <Button variant="primary" size="m" icon="plus" disabled={session === null} onclick={openNew}>Add rule</Button>
  {/snippet}
</PageHeader>

{#if organise.syncError}
  <p class="notice" role="status">Could not refresh rules from the phone: {organise.syncError}</p>
{/if}

{#if organise.rules.length === 0}
  <EmptyState
    title="No merchant rules yet"
    body="Add a contains-match to file matching spends automatically. Rules run again on connect and refresh."
  />
{:else}
  <ul class="panel" aria-label="Merchant rules">
    {#each paged.items as rule (rule.id)}
      {@const payeeId = payeeIdOfRule(rule)}
      <li>
        <span class="copy">
          {#if payeeId === null}
            If merchant contains <strong>{rule.merchantContains}</strong>
          {:else}
            For <a href={hrefFor({ name: "merchant", counterpartyId: payeeId })}>{payeeNameOf(rule)}</a>
          {/if}
          → {labelCategory(rule.categoryId, ledger.categories)}
        </span>
        <span class="row-actions">
          <Button variant="ghost" size="m" onclick={() => openEdit(rule)}>Edit</Button>
          {#if payeeId === null}
            <Button variant="ghost" size="m" disabled={session === null} onclick={() => void removeRule(rule)}>
              Remove
            </Button>
          {/if}
        </span>
      </li>
    {/each}
  </ul>
  <div class="pager">
    <PaginationBar
      page={paged.page}
      pageCount={paged.pageCount}
      from={paged.from}
      to={paged.to}
      total={paged.total}
      label="Rules pagination"
      onPageChange={(next: number) => {
        page = next;
      }}
    />
  </div>
{/if}

<SidePanel
  open={panel !== null}
  title={panel?.mode === "edit" ? "Edit rule" : "New rule"}
  onclose={() => (panel = null)}
>
  <form id="rule-form" class="form" onsubmit={saveRule} novalidate>
    {#if editingPayeeRule && panel?.mode === "edit"}
      <p class="hint">
        This rule belongs to {payeeNameOf(panel.rule)}. You can change its category here; it stays linked to that merchant.
      </p>
    {:else}
      <Field
        id="rule-contains"
        label="Merchant contains"
        placeholder="dominos"
        bind:value={merchantContains}
        error={containsError ?? undefined}
        disabled={saving}
      />
    {/if}
    <Select
      id="rule-category"
      label="Category"
      value={categoryId}
      options={categoryOptions}
      onchange={(next: string) => (categoryId = next)}
    />
    {#if formError}<p class="error" role="alert">{formError}</p>{/if}
  </form>
  {#snippet footer()}
    <Button variant="secondary" size="m" onclick={() => (panel = null)}>Cancel</Button>
    <Button variant="primary" size="m" type="submit" loading={saving} form="rule-form">Save rule</Button>
  {/snippet}
</SidePanel>

<style>
  .notice,
  .hint {
    margin: 0 0 var(--space-16);
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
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

  li {
    display: flex;
    flex-wrap: wrap;
    justify-content: space-between;
    gap: var(--space-8) var(--space-16);
    align-items: center;
    min-height: var(--space-48);
    border-bottom: 1px solid var(--v3-line-soft);
  }

  li:last-child {
    border-bottom: 0;
  }

  .copy {
    min-width: 0;
    flex: 1 1 12rem;
    overflow-wrap: anywhere;
    font: var(--v3-type-body-m);
  }

  .copy a {
    color: var(--v3-text-1);
    text-decoration: underline;
  }

  .row-actions {
    display: flex;
    gap: var(--space-4);
    flex-shrink: 0;
  }

  .pager {
    margin-top: var(--space-16);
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
