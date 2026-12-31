<script lang="ts">
  import { untrack } from "svelte";
  import type { InboxItem } from "../../api/parity/inbox";
  import type { TransactionEdit } from "../../api/parity/spends";
  import { catalogOptions } from "../../categories";
  import { formatOccurredAt } from "../../format/money";
  import { parseRupeesToMinor } from "../../format/parseAmount";
  import { epochToIstInputs, istInputsToEpochMs } from "../../inbox/inboxLogic";
  import { inbox } from "../../inbox/inbox.svelte";
  import { ledger } from "../../store/ledger.svelte";
  import Button from "../ds/Button.svelte";
  import Field from "../ds/Field.svelte";
  import Segmented from "../ds/Segmented.svelte";
  import Select from "../ds/Select.svelte";
  import SidePanel from "../ds/SidePanel.svelte";

  type Props = { item: InboxItem };

  let { item }: Props = $props();

  const CHANNELS: readonly string[] = ["UPI", "IMPS", "NEFT", "RTGS", "ATM", "POS", "CARD", "ONLINE", "WALLET", "UNKNOWN"];
  const TYPES = [
    { value: "DEBIT", label: "Money out" },
    { value: "CREDIT", label: "Money in" },
    { value: "TRANSFER", label: "Own transfer" },
  ] as const;

  const seed: InboxItem = untrack(() => item);
  const original = epochToIstInputs(seed.occurredAtEpochMs);
  let amountText: string = $state(seed.amountMinor === null ? "" : formatPlain(seed.amountMinor));
  let merchant: string = $state(seed.merchantName ?? "");
  let categoryId: string = $state(seed.categoryId ?? seed.suggestedCategoryId ?? "");
  let accountId: string = $state(seed.accountId ?? "");
  let date: string = $state(original.date);
  let time: string = $state(original.time);
  let type: "DEBIT" | "CREDIT" | "TRANSFER" = $state(seed.type === "CREDIT" || seed.type === "TRANSFER" ? seed.type : "DEBIT");
  let channel: string = $state(CHANNELS.includes(seed.channel ?? "") ? (seed.channel as string) : "UNKNOWN");
  let digits: string = $state(seed.instrumentLastDigits ?? "");
  let note: string = $state(seed.note ?? "");
  let counterpartyAccountId: string = $state(seed.transferCounterpartyAccountId ?? "");
  let showMore: boolean = $state(false);
  let saving: boolean = $state(false);
  let errors: Partial<Record<"amount" | "date" | "transfer", string>> = $state({});

  const categoryOptions = $derived(catalogOptions(ledger.categories).map((option) => ({ value: option.id, label: option.label })));
  const accountOptions = $derived([
    { value: "", label: "No account yet" },
    ...ledger.approvedAccounts.map((account) => ({
      value: account.id,
      label: `${account.displayName}${account.lastDigits ? ` ••${account.lastDigits}` : ""}`,
    })),
  ]);
  const channelOptions = $derived(CHANNELS.map((value) => ({ value, label: value })));

  function formatPlain(minor: number): string {
    return (minor / 100).toFixed(2).replace(/\.00$/, "");
  }

  async function save(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    if (saving) return;
    const amountMinor: number | null = parseRupeesToMinor(amountText);
    const occurred: number | null =
      date === original.date && time === original.time ? item.occurredAtEpochMs : istInputsToEpochMs(date, time);
    errors = {
      amount: amountMinor === null ? "Enter an amount in rupees, like 340 or 1,250.50." : undefined,
      date: occurred === null ? "Enter a date and time." : undefined,
      transfer: type === "TRANSFER" && counterpartyAccountId === "" ? "Choose the account this money moved to." : undefined,
    };
    if (amountMinor === null || occurred === null || errors.transfer !== undefined) {
      showMore = showMore || errors.transfer !== undefined;
      return;
    }
    const edit: Omit<TransactionEdit, "updatedAtEpochMs" | "creditLimitMinor"> = {
      amountMinor,
      merchantName: merchant.trim() === "" ? null : merchant.trim(),
      type,
      channel,
      instrumentLastDigits: digits.trim() === "" ? null : digits.trim(),
      accountId: accountId === "" ? null : accountId,
      transferCounterpartyAccountId: type === "TRANSFER" ? counterpartyAccountId : null,
      note: note.trim() === "" ? null : note.trim(),
      tags: item.tags,
      categoryId: categoryId === "" ? item.suggestedCategoryId : categoryId,
      occurredAtEpochMs: occurred,
    };
    saving = true;
    const saved: boolean = await inbox.saveEdit(item, edit);
    saving = false;
    if (saved && inbox.prompt?.kind === "edit") inbox.close();
  }
</script>

<SidePanel open title="Edit and approve" onclose={() => inbox.close()}>
  <form id="inbox-edit-form" class="form" onsubmit={save} novalidate>
    <p class="text-body-s source">
      {item.accountDisplayName ?? "No card matched"} · {formatOccurredAt(item.occurredAtEpochMs)}
    </p>

    <Field label="Amount" prefix="₹" inputmode="decimal" bind:value={amountText} error={errors.amount} />
    <Field label="Payee" bind:value={merchant} placeholder="Who was it paid to?" />
    <Select id="inbox-edit-category" label="Category" bind:value={categoryId} options={categoryOptions} helper={categoryId === "" ? "Uses the suggestion" : undefined} />
    <Select id="inbox-edit-account" label="Paid with" bind:value={accountId} options={accountOptions} />

    <div class="when">
      <label class="field">
        <span class="text-label-m">Date</span>
        <input class="control" type="date" bind:value={date} aria-invalid={errors.date ? "true" : undefined} />
      </label>
      <label class="field">
        <span class="text-label-m">Time (IST)</span>
        <input class="control" type="time" bind:value={time} />
      </label>
    </div>
    {#if errors.date}<p class="error text-body-s" role="alert">{errors.date}</p>{/if}

    <Button variant="ghost" size="m" onclick={() => (showMore = !showMore)} aria-expanded={showMore}>
      {showMore ? "Less" : "More"}: type, channel, digits, note and raw alert
    </Button>

    {#if showMore}
      <fieldset class="more">
        <legend class="text-label-m">Type</legend>
        <Segmented label="Type" options={TYPES} value={type} onchange={(next) => (type = next)} />
        {#if type === "TRANSFER"}
          <Select
            id="inbox-edit-transfer"
            label="Moved to"
            bind:value={counterpartyAccountId}
            options={[{ value: "", label: "Choose an account" }, ...ledger.approvedAccounts.map((account) => ({ value: account.id, label: account.displayName }))]}
            helper={errors.transfer}
          />
        {/if}
        <Select id="inbox-edit-channel" label="Channel" bind:value={channel} options={channelOptions} />
        <Field label="Card or account digits" bind:value={digits} inputmode="numeric" placeholder="4 digits" />
        <Field label="Note" bind:value={note} placeholder="Optional" />
        <p class="text-body-s">Tags: {item.tags.length > 0 ? item.tags.join(", ") : "none"}</p>
        <details>
          <summary class="text-label-m">Raw alert</summary>
          <pre class="raw text-body-s">{item.text}</pre>
        </details>
      </fieldset>
    {/if}
  </form>

  {#snippet footer()}
    <Button variant="secondary" size="m" onclick={() => inbox.close()}>Cancel</Button>
    <Button variant="primary" size="m" type="submit" loading={saving} form="inbox-edit-form">Save and approve</Button>
  {/snippet}
</SidePanel>

<style>
  .form {
    display: grid;
    gap: var(--space-16);
  }

  .source,
  .error {
    margin: 0;
    color: var(--v3-text-2);
  }

  .error {
    color: var(--c-status-overdue);
  }

  .when {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: var(--space-12);
  }

  .field {
    display: grid;
    gap: var(--space-4);
  }

  .more {
    display: grid;
    gap: var(--space-16);
    margin: 0;
    padding: 0;
    border: 0;
  }

  .raw {
    overflow-wrap: anywhere;
    white-space: pre-wrap;
    color: var(--v3-text-2);
  }
</style>
