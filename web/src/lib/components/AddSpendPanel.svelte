<script lang="ts">
  import type { CreateTransactionRequest } from "../api/types";
  import { catalogOptions } from "../categories";
  import { formatInrWhole } from "../format/money";
  import { parseRupeesToMinor } from "../format/parseAmount";
  import { describeError, ledger } from "../store/ledger.svelte";
  import Button from "./ds/Button.svelte";
  import Field from "./ds/Field.svelte";
  import Select from "./ds/Select.svelte";
  import SidePanel from "./ds/SidePanel.svelte";

  type Props = {
    open: boolean;
    onclose: () => void;
  };

  let { open, onclose }: Props = $props();

  let amount: string = $state("");
  let merchant: string = $state("");
  let categoryId: string = $state("");
  let accountId: string = $state("");
  let amountError: string | null = $state(null);
  let formError: string | null = $state(null);
  let saving: boolean = $state(false);

  const categoryOptions = $derived([
    { value: "", label: "No category yet" },
    ...catalogOptions(ledger.categories).map((row) => ({ value: row.id, label: row.label })),
  ]);
  const accountOptions = $derived([
    { value: "", label: "Cash, no card or account" },
    ...ledger.approvedAccounts.map((account) => ({ value: account.id, label: account.displayName })),
  ]);

  $effect(() => {
    if (!open) return;
    amount = "";
    merchant = "";
    categoryId = "";
    accountId = "";
    amountError = null;
    formError = null;
  });

  async function save(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    if (saving) return;
    const amountMinor: number | null = parseRupeesToMinor(amount);
    if (amountMinor === null) {
      amountError = "Enter an amount in rupees, like 520 or 1,250.50.";
      return;
    }
    amountError = null;
    formError = null;
    const name: string = merchant.trim();
    const body: CreateTransactionRequest = {
      amountMinor,
      merchantName: name === "" ? null : name,
      type: "DEBIT",
      channel: "UNKNOWN",
      accountId: accountId === "" ? null : accountId,
      categoryId: categoryId === "" ? null : categoryId,
    };
    saving = true;
    try {
      await ledger.addSpend(body);
      onclose();
      ledger.showToast({ message: `Added ${formatInrWhole(amountMinor)}${name === "" ? "" : ` at ${name}`}.` });
    } catch (err) {
      formError = describeError(err);
    } finally {
      saving = false;
    }
  }
</script>

<SidePanel open={open} title="Add a spend" onclose={onclose}>
  <form id="add-spend-form" class="form" onsubmit={save} novalidate>
    <Field
      id="add-amount"
      label="Amount (₹)"
      prefix="₹"
      inputmode="decimal"
      placeholder="0"
      bind:value={amount}
      error={amountError ?? undefined}
    />
    <Field id="add-merchant" label="Merchant or note" placeholder="Corner Store" bind:value={merchant} />
    <Select id="add-category" label="Category" value={categoryId} options={categoryOptions} onchange={(v) => (categoryId = v)} />
    <Select id="add-account" label="Paid with" value={accountId} options={accountOptions} onchange={(v) => (accountId = v)} />
    <p class="hint">Saved on your phone as a reviewed spend. It is not sent to the Inbox.</p>
    {#if formError}<p class="error" role="alert">{formError}</p>{/if}
  </form>
  {#snippet footer()}
    <Button variant="secondary" size="m" onclick={onclose}>Cancel</Button>
    <Button variant="primary" size="m" type="submit" loading={saving} form="add-spend-form">Add spend</Button>
  {/snippet}
</SidePanel>

<style>
  .form {
    display: grid;
    gap: var(--space-16);
    padding-bottom: var(--space-8);
  }

  .hint {
    margin: 0;
    color: var(--v3-text-3);
    font: var(--v3-type-body-s);
  }

  .error {
    margin: 0;
    color: var(--v3-state-over);
    font: var(--v3-type-body-m);
  }
</style>
