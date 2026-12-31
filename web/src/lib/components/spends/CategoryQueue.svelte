<script lang="ts">
  import type { SyncTransaction } from "../../api/types";
  import { catalogOptions } from "../../categories";
  import { formatInrWhole, formatClockTime } from "../../format/money";
  import { istDayLabel } from "../../spends/istTime";
  import { applyCategories, bulkMessage } from "../../spends/spendActions";
  import { loadRules, saveRules, type MerchantRule } from "../../rules/merchantRules";
  import { ledger } from "../../store/ledger.svelte";
  import Button from "../ds/Button.svelte";
  import Dialog from "../ds/Dialog.svelte";
  import Switch from "../ds/Switch.svelte";
  import { keyboardTarget } from "./keyboard";

  type Props = {
    ids: readonly string[];
    onclose: () => void;
  };

  let { ids, onclose }: Props = $props();

  const QUICK_KEYS: number = 8;
  let index: number = $state(0);
  let picked: string | null = $state(null);
  let remember: boolean = $state(false);
  let saving: boolean = $state(false);
  let message: string | null = $state(null);

  const options = $derived(catalogOptions(ledger.categories).slice(0, QUICK_KEYS));
  const current: SyncTransaction | undefined = $derived(
    index < ids.length ? ledger.rows.get(ids[index]) : undefined,
  );
  const remaining: number = $derived(ids.length - index);

  function next(): void {
    index += 1;
    picked = null;
    message = null;
  }

  function addRule(row: SyncTransaction, categoryId: string): void {
    const name: string = row.merchantName?.trim() ?? "";
    if (name === "") return;
    const rules: MerchantRule[] = loadRules();
    rules.push({ id: `rule-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`, merchantContains: name, categoryId });
    saveRules(rules);
  }

  async function save(): Promise<void> {
    const row: SyncTransaction | undefined = current;
    if (row === undefined || picked === null || saving) return;
    saving = true;
    const result = await applyCategories([{ id: row.id, categoryId: picked }]);
    saving = false;
    const copy: string | null = bulkMessage("Categorised", result);
    if (result.done === 1) {
      if (remember) addRule(row, picked);
      next();
      if (ids.length === index) {
        ledger.showToast({ message: "No spends need a category now." });
        onclose();
      }
    } else {
      message = copy;
    }
  }

  function skip(): void {
    next();
    if (index >= ids.length) onclose();
  }

  function onKey(event: KeyboardEvent): void {
    if (keyboardTarget(event)) return;
    const digit: number = Number(event.key);
    if (Number.isInteger(digit) && digit >= 1 && digit <= options.length) {
      picked = options[digit - 1].id;
      event.preventDefault();
    } else if (event.key === "Enter") {
      event.preventDefault();
      void save();
    } else if (event.key.toLowerCase() === "s") {
      event.preventDefault();
      skip();
    }
  }
</script>

<svelte:window onkeydown={onKey} />

<Dialog open title="Needs a category" onclose={onclose}>
  {#if current === undefined}
    <p class="body">All done. Nothing else needs a category.</p>
  {:else}
    <div class="item">
      <p class="progress">{index + 1} of {ids.length}, {remaining} left in this list</p>
      <p class="merchant">{current.merchantName?.trim() || "Unnamed spend"}</p>
      <p class="detail">
        {formatInrWhole(current.amountMinor)}, {istDayLabel(current.occurredAtEpochMs, Date.now())}, {formatClockTime(current.occurredAtEpochMs)}
        {ledger.accountName(current.accountId) ? `, ${ledger.accountName(current.accountId)}` : ""}
      </p>
    </div>
    <div class="choices" role="group" aria-label="Category">
      {#each options as option, i (option.id)}
        <button
          type="button"
          class="choice"
          class:picked={picked === option.id}
          aria-pressed={picked === option.id}
          onclick={() => (picked = option.id)}
        >
          <kbd>{i + 1}</kbd>{option.label}
        </button>
      {/each}
    </div>
    <div class="remember">
      <Switch checked={remember} label="Remember this merchant" onchange={(v) => (remember = v)} />
    </div>
    <p class="keys">Number picks a category. Enter saves and goes to the next. S skips.</p>
    {#if message}<p class="err" role="alert">{message}</p>{/if}
  {/if}

  {#snippet actions()}
    {#if current === undefined}
      <Button variant="primary" size="m" onclick={onclose}>Close</Button>
    {:else}
      <Button variant="secondary" size="m" onclick={skip}>Skip</Button>
      <Button variant="primary" size="m" loading={saving} disabled={picked === null} onclick={() => void save()}>Save and next</Button>
    {/if}
  {/snippet}
</Dialog>

<style>
  .body,
  .progress,
  .detail,
  .keys {
    margin: 0;
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }

  .item {
    display: grid;
    gap: var(--space-4);
  }

  .merchant {
    margin: 0;
    font: var(--v3-type-title-m);
  }

  .choices {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-8);
  }

  .choice {
    display: inline-flex;
    align-items: center;
    gap: var(--space-8);
    min-height: var(--space-40);
    padding: 0 var(--space-12);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-full);
    background: var(--v3-surface-2);
    color: var(--v3-text-1);
    font: var(--v3-type-label-m);
    cursor: pointer;
  }

  .choice.picked {
    background: var(--v3-action-fill);
    color: var(--v3-action-on);
  }

  .choice:focus-visible {
    outline: 2px solid var(--c-focus-ring);
    outline-offset: 2px;
  }

  kbd {
    font: var(--v3-type-label-s);
    opacity: 0.8;
  }

  .err {
    margin: 0;
    color: var(--v3-state-over);
    font: var(--v3-type-body-s);
  }
</style>
