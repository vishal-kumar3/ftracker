<script lang="ts">
  import { catalogOptions } from "../categories";
  import { formatInrWhole } from "../format/money";
  import { parseRupeesToMinor } from "../format/parseAmount";
  import { istDateKey } from "../spends/istTime";
  import { newSpendBody, type ReceivedKind, type SpendSegment } from "../spends/newSpend";
  import { CHANNELS } from "../spends/spendDraft";
  import { describeError, ledger } from "../store/ledger.svelte";
  import Button from "./ds/Button.svelte";
  import Field from "./ds/Field.svelte";
  import Segmented from "./ds/Segmented.svelte";
  import Select from "./ds/Select.svelte";
  import SidePanel from "./ds/SidePanel.svelte";

  type Props = {
    open: boolean;
    onclose: () => void;
  };

  let { open, onclose }: Props = $props();

  let segment: SpendSegment = $state("spent");
  let receivedKind: ReceivedKind = $state("friend");
  let amount: string = $state("");
  let merchant: string = $state("");
  let categoryId: string = $state("");
  let accountId: string = $state("");
  let transferAccountId: string = $state("");
  let date: string = $state("");
  let channel: string = $state("UNKNOWN");
  let note: string = $state("");
  let tagsText: string = $state("");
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
  const channelOptions = CHANNELS.map((value) => ({ value, label: value === "UNKNOWN" ? "Not set" : value }));

  $effect(() => {
    if (!open) return;
    segment = "spent";
    receivedKind = "friend";
    amount = "";
    merchant = "";
    categoryId = "";
    accountId = "";
    transferAccountId = "";
    date = istDateKey(Date.now());
    channel = "UNKNOWN";
    note = "";
    tagsText = "";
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
    const body = newSpendBody(
      { segment, receivedKind, amountMinor, merchant, categoryId, accountId, transferAccountId, date, channel, note, tagsText },
      ledger.approvedAccounts,
      Date.now(),
    );
    if (typeof body === "string") {
      formError = body;
      return;
    }
    const name: string = body.merchantName ?? "";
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
    <Segmented
      label="What happened"
      options={[
        { value: "spent", label: "Spent" },
        { value: "received", label: "Received" },
        { value: "moved", label: "Moved" },
      ]}
      value={segment}
      onchange={(value) => (segment = value as SpendSegment)}
    />
    <Field
      id="add-amount"
      label="Amount (₹)"
      prefix="₹"
      inputmode="decimal"
      placeholder="0"
      bind:value={amount}
      error={amountError ?? undefined}
    />
    {#if segment === "received"}
      <Select
        id="add-received"
        label="Kind of money"
        value={receivedKind}
        options={[
          { value: "friend", label: "A friend paid me back" },
          { value: "refund", label: "Refund" },
          { value: "income", label: "Income" },
        ]}
        onchange={(v) => (receivedKind = v as ReceivedKind)}
      />
    {/if}
    {#if segment !== "moved"}
      <Field id="add-merchant" label={segment === "spent" ? "Merchant or note" : "Who from"} placeholder="Corner Store" bind:value={merchant} />
    {/if}
    {#if segment === "spent"}
      <Select id="add-category" label="Category" value={categoryId} options={categoryOptions} onchange={(v) => (categoryId = v)} />
    {/if}
    <Select id="add-account" label={segment === "spent" ? "Paid with" : segment === "received" ? "Into" : "From"} value={accountId} options={accountOptions} onchange={(v) => (accountId = v)} />
    {#if segment === "moved"}
      <Select id="add-to" label="To" value={transferAccountId} options={[{ value: "", label: "Choose an account" }, ...accountOptions.slice(1)]} onchange={(v) => (transferAccountId = v)} />
    {/if}
    <Field id="add-date" label="Date" type="date" bind:value={date} />
    <Select id="add-channel" label="How" value={channel} options={channelOptions} onchange={(v) => (channel = v)} />
    <Field id="add-note" label="Note" bind:value={note} />
    <Field id="add-tags" label="Tags" helper="Comma separated, 8 at most" bind:value={tagsText} />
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
