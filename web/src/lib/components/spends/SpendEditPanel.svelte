<script lang="ts">
  import { untrack } from "svelte";
  import type { SyncTransaction } from "../../api/types";
  import { catalogOptions } from "../../categories";
  import { formatClockTime, formatInrWhole } from "../../format/money";
  import { navigate } from "../../router";
  import { ledger } from "../../store/ledger.svelte";
  import { CHANNELS, checkDraft, editFromDraft, hasDraftErrors, openDraft, refreshedDraft, type DraftErrors, type OpenDraft, type SpendDraft } from "../../spends/spendDraft";
  import { kindOf, kindOptionsFor, withKind, type MoneyKind } from "../../spends/kindOfMoney";
  import { saveSpendEdit } from "../../spends/spendActions";
  import { istDateKey } from "../../spends/istTime";
  import Button from "../ds/Button.svelte";
  import Field from "../ds/Field.svelte";
  import Segmented from "../ds/Segmented.svelte";
  import Select from "../ds/Select.svelte";
  import SidePanel from "../ds/SidePanel.svelte";

  type Props = {
    row: SyncTransaction;
    onclose: () => void;
    ondelete: (row: SyncTransaction) => void;
    /** False opens it as a modal panel, for screens without a side column. */
    docked?: boolean;
  };

  let { row, onclose, ondelete, docked = true }: Props = $props();

  const first: OpenDraft = untrack(() => openDraft(row));
  let opened: OpenDraft = first;
  let draft: SpendDraft = $state(first.draft);
  let tagsText: string = $state(first.tagsText);
  let errors: DraftErrors = $state({});
  let formError: string | null = $state(null);
  let notice: string | null = $state(null);
  let saving: boolean = $state(false);

  function splitTags(text: string): string[] {
    return text.split(",").map((tag: string): string => tag.trim()).filter((tag: string): boolean => tag !== "");
  }

  // The bulk bar, the queue, Undo or a refresh can change this row while the form is open.
  $effect(() => {
    const next: SyncTransaction = row;
    untrack(() => {
      const fresh: OpenDraft | null = refreshedDraft(opened, next);
      if (fresh === null) return;
      opened = fresh;
      draft = fresh.draft;
      tagsText = fresh.tagsText;
      errors = {};
      formError = null;
      notice = saving ? null : "This spend changed. The form now shows the latest; make your edit again.";
    });
  });

  const kind: MoneyKind = $derived(kindOf({ type: draft.type, tags: splitTags(tagsText) }));
  const kindOptions = $derived(kindOptionsFor(draft.type).map((o) => ({ value: o.value, label: o.label })));
  const categoryOptions = $derived([
    { value: "", label: "No category yet" },
    ...catalogOptions(ledger.categories).map((c) => ({ value: c.id, label: c.label })),
  ]);
  const accountOptions = $derived([
    { value: "", label: "Cash, no card or account" },
    ...ledger.approvedAccounts.map((a) => ({ value: a.id, label: a.displayName })),
  ]);
  const transferOptions = $derived(
    ledger.approvedAccounts
      .filter((a) => a.id !== draft.accountId)
      .map((a) => ({ value: a.id, label: a.displayName })),
  );
  const channelOptions = $derived(CHANNELS.map((c) => ({ value: c, label: c })));
  const typeOptions = [
    { value: "DEBIT", label: "Expense" },
    { value: "CREDIT", label: "Income" },
    { value: "TRANSFER", label: "Transfer" },
  ];
  const headerAccount: string = $derived(ledger.accountName(row.accountId) ?? "Cash");

  function onKindChange(value: string): void {
    tagsText = withKind(splitTags(tagsText), value as MoneyKind).join(", ");
  }

  function onTypeChange(value: string): void {
    draft.type = value;
    if (value !== "TRANSFER") draft.transferAccountId = "";
    tagsText = withKind(splitTags(tagsText), kindOf({ type: value, tags: splitTags(tagsText) })).join(", ");
  }

  async function save(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    if (saving) return;
    const current: SyncTransaction | undefined = ledger.rows.get(row.id);
    if (current === undefined || current.deletedAtEpochMs !== null) {
      formError = "This spend was deleted on the phone.";
      return;
    }
    const payload: SpendDraft = { ...draft, tags: splitTags(tagsText) };
    const checked = checkDraft(payload, Date.now());
    errors = checked.errors;
    if (hasDraftErrors(checked.errors)) return;
    saving = true;
    formError = null;
    notice = null;
    const outcome = await saveSpendEdit(opened.base, editFromDraft(opened.base, payload, checked));
    saving = false;
    if (outcome.kind === "saved") {
      ledger.showToast({ message: "Spend saved." });
    } else if (outcome.kind === "conflict") {
      ledger.showToast({ message: "Changed on your phone. Showing the phone's version." });
    } else {
      formError = outcome.message;
    }
  }

</script>

<SidePanel open title="Edit spend" {docked} onclose={onclose}>
  <div class="panel-body">
    <section class="summary" aria-label="Spend summary">
      <p class="meta">{headerAccount}, {istDateKey(row.occurredAtEpochMs)} · {formatClockTime(row.occurredAtEpochMs)}</p>
      <p class="merchant">{row.merchantName?.trim() || "Unnamed spend"}</p>
      <p class="amount">{formatInrWhole(row.amountMinor)}</p>
      {#if row.isPossibleDuplicate}
        <p class="flag">Possible duplicate. Left out of spend totals.</p>
      {/if}
    </section>

    <form id="spend-edit-form" class="form" onsubmit={save} novalidate>
      <div class="pair">
        <Field id="edit-amount" label="Amount (₹)" prefix="₹" inputmode="decimal" bind:value={draft.amount} error={errors.amount} />
        <Field id="edit-date" label="Date" type="date" bind:value={draft.date} error={errors.date} />
      </div>
      <Field id="edit-merchant" label="Merchant" bind:value={draft.merchant} />
      <div class="pair">
        <Field id="edit-time" label="Time" type="time" bind:value={draft.time} error={errors.time} />
        <Field id="edit-digits" label="Card or account digits" inputmode="numeric" bind:value={draft.digits} error={errors.digits} />
      </div>

      <div class="group">
        <span class="group-label" id="edit-type-label">Type</span>
        <Segmented label="Type" options={typeOptions} value={draft.type} onchange={onTypeChange} />
      </div>

      <div class="pair">
        <Select id="edit-channel" label="Paid with" value={draft.channel} options={channelOptions} onchange={(v) => (draft.channel = v)} />
        <Select id="edit-account" label="Account" value={draft.accountId} options={accountOptions} onchange={(v) => (draft.accountId = v)} />
      </div>
      {#if draft.type === "TRANSFER"}
        <Select id="edit-transfer" label="Moved to" value={draft.transferAccountId} options={[{ value: "", label: "Choose an account" }, ...transferOptions]} onchange={(v) => (draft.transferAccountId = v)} />
      {/if}

      <Select id="edit-category" label="Category" value={draft.categoryId} options={categoryOptions} onchange={(v) => (draft.categoryId = v)} />
      {#if draft.type !== "TRANSFER"}
        <Select id="edit-kind" label="Kind of money" value={kind} options={kindOptions} onchange={onKindChange} />
      {/if}

      <div class="group">
        <label class="group-label" for="edit-note">Note</label>
        <textarea id="edit-note" class="note" rows="2" maxlength="600" bind:value={draft.note} aria-invalid={errors.note ? "true" : undefined}></textarea>
        {#if errors.note}<p class="err">{errors.note}</p>{/if}
      </div>
      <Field id="edit-tags" label="Tags" helper="Comma separated, 8 at most" bind:value={tagsText} error={errors.tags} />

      {#if row.descriptionRaw}
        <div class="group">
          <p class="group-label">Bank message</p>
          <p class="bank">{row.descriptionRaw}</p>
          <p class="hint">Kept on this phone. Read only here.</p>
        </div>
      {/if}

      {#if row.counterpartyId}
        <button type="button" class="link" onclick={() => navigate({ name: "merchant", counterpartyId: row.counterpartyId ?? "" })}>
          Open merchant page
        </button>
      {/if}

      {#if notice}<p class="hint" role="status">{notice}</p>{/if}
      {#if formError}<p class="err" role="alert">{formError}</p>{/if}
    </form>
  </div>

  {#snippet footer()}
    <Button variant="danger" size="m" onclick={() => ondelete(row)}>Delete</Button>
    <Button variant="primary" size="m" type="submit" loading={saving} form="spend-edit-form">Save changes</Button>
  {/snippet}
</SidePanel>

<style>
  .panel-body {
    display: grid;
    gap: var(--space-16);
    align-content: start;
    min-width: 0;
  }

  .summary {
    display: grid;
    gap: var(--space-4);
    padding: var(--space-16);
    border-radius: var(--radius-md);
    background: var(--v3-surface-3);
  }

  .meta,
  .hint {
    margin: 0;
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
  }

  .merchant {
    margin: 0;
    font: var(--v3-type-title-m);
  }

  .amount {
    margin: 0;
    font: var(--v3-type-title-l);
    font-variant-numeric: tabular-nums;
  }

  .flag,
  .err {
    margin: 0;
    color: var(--v3-state-over);
    font: var(--v3-type-body-s);
  }

  .form {
    display: grid;
    gap: var(--space-16);
    min-width: 0;
  }

  .pair {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
    gap: var(--space-12);
  }

  .group {
    display: grid;
    gap: var(--space-8);
  }

  .group-label {
    color: var(--v3-text-2);
    font: var(--v3-type-label-s);
  }

  .note {
    min-height: var(--space-64);
    padding: var(--space-8) var(--space-12);
    border: 1px solid var(--v3-line-control);
    border-radius: var(--radius-md);
    background: var(--v3-surface-1);
    color: var(--v3-text-1);
    font: var(--v3-type-body-m);
    resize: vertical;
  }

  .note:focus-visible {
    outline: 2px solid var(--c-focus-ring);
    outline-offset: 2px;
  }

  .bank {
    margin: 0;
    padding: var(--space-12);
    border-radius: var(--radius-md);
    background: var(--v3-surface-2);
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
    white-space: pre-wrap;
    word-break: break-word;
  }

  .link {
    justify-self: start;
    padding: 0;
    border: 0;
    background: transparent;
    color: var(--v3-text-1);
    font: var(--v3-type-label-m);
    text-decoration: underline;
    cursor: pointer;
  }

  @media (max-width: 480px) {
    .pair {
      grid-template-columns: minmax(0, 1fr);
    }
  }
</style>
