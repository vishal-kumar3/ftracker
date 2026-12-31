<script lang="ts">
  import { catalogOptions } from "../../categories";
  import { kindOptionsFor, kindPlan, type MoneyKind } from "../../spends/kindOfMoney";
  import type { SyncTransaction } from "../../api/types";
  import { ledger } from "../../store/ledger.svelte";
  import { applyCategories, applyTags, bulkMessage, type BulkResult } from "../../spends/spendActions";
  import Button from "../ds/Button.svelte";
  import Select from "../ds/Select.svelte";

  type Props = {
    rows: readonly SyncTransaction[];
    onclear: () => void;
    onDelete: () => void;
  };

  let { rows, onclear, onDelete }: Props = $props();

  const categoryOptions = $derived([
    { value: "", label: "Set category…" },
    { value: "none", label: "No category" },
    ...catalogOptions(ledger.categories).map((c) => ({ value: c.id, label: c.label })),
  ]);
  const allCredits: boolean = $derived(rows.every((row) => row.type === "CREDIT"));
  const kindOptions = $derived([
    { value: "", label: "Set kind of money…" },
    ...kindOptionsFor(allCredits ? "CREDIT" : "DEBIT").map((o) => ({ value: o.value, label: o.label })),
  ]);
  /** Bumped after each pick so the native selects go back to their placeholder. */
  let pickNonce: number = $state(0);

  /** Undo restores each row's own previous value, so bulk changes stay reversible. */
  async function setCategory(value: string): Promise<void> {
    pickNonce += 1;
    if (value === "") return;
    const before = rows.map((row) => ({ id: row.id, categoryId: row.categoryId }));
    const categoryId: string | null = value === "none" ? null : value;
    const result: BulkResult = await applyCategories(rows.map((row) => ({ id: row.id, categoryId })));
    announce(result, "Categorised", () => applyCategories(before));
  }

  async function setKind(value: string): Promise<void> {
    pickNonce += 1;
    if (value === "") return;
    const plan = kindPlan(rows, value as MoneyKind);
    const planned = new Set(plan.map((item) => item.id));
    const before = rows.filter((row) => planned.has(row.id)).map((row) => ({ id: row.id, tags: [...(row.tags ?? [])] }));
    const skipped: number = rows.length - plan.length;
    const result: BulkResult = await applyTags(plan);
    const note: string = skipped > 0 ? ` (${skipped} of another type left as is)` : "";
    announce(result, "Kind of money set", () => applyTags(before), note);
  }

  function announce(result: BulkResult, verb: string, undo: () => Promise<BulkResult>, note: string = ""): void {
    const canUndo: boolean = result.done > 0 && result.conflicts === 0;
    ledger.showToast({
      message: `${bulkMessage(verb, result) ?? `${verb}.`}${note}`,
      actionLabel: canUndo ? "Undo" : undefined,
      onAction: canUndo
        ? async () => {
            const reverted: BulkResult = await undo();
            ledger.showToast({ message: bulkMessage("Undone", reverted) ?? "Undone." });
          }
        : undefined,
    });
  }
</script>

<div class="bar" role="region" aria-label="Selected spends">
  <p class="count"><strong>{rows.length}</strong> selected</p>
  <div class="pick">
    {#key pickNonce}
      <Select id="bulk-category" label="Category" value="" options={categoryOptions} onchange={(v) => void setCategory(v)} />
      <Select id="bulk-kind" label="Kind of money" value="" options={kindOptions} onchange={(v) => void setKind(v)} />
    {/key}
  </div>
  <div class="actions">
    <Button variant="danger" size="m" onclick={onDelete}>Delete</Button>
    <Button variant="secondary" size="m" onclick={onclear}>Clear</Button>
  </div>
</div>

<style>
  .bar {
    position: fixed;
    bottom: calc(var(--space-64) + var(--space-32));
    left: 50%;
    z-index: 40;
    display: flex;
    flex-wrap: wrap;
    align-items: flex-end;
    gap: var(--space-16);
    width: min(720px, calc(100vw - var(--space-32)));
    padding: var(--space-12) var(--space-16);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-lg);
    background: var(--v3-surface-3);
    color: var(--v3-text-1);
    transform: translateX(-50%);
  }

  .count {
    margin: 0;
    align-self: center;
    font: var(--v3-type-body-m);
  }

  .pick {
    display: flex;
    flex: 1;
    flex-wrap: wrap;
    gap: var(--space-12);
    min-width: 0;
  }

  .actions {
    display: flex;
    gap: var(--space-8);
  }
</style>
