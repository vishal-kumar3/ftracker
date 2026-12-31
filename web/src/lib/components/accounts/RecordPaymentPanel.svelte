<script lang="ts">
  import { markBillPaid, recordPartPayment } from "../../accounts/accountActions";
  import { parseRupeesToMinor } from "../../format/parseAmount";
  import { formatInrMajor } from "../../format/money";
  import { outstandingMinor, partPaymentError } from "../../analytics/paymentMath";
  import type { SyncStatement } from "../../api/types";
  import Button from "../ds/Button.svelte";
  import Field from "../ds/Field.svelte";
  import Segmented from "../ds/Segmented.svelte";
  import SidePanel from "../ds/SidePanel.svelte";

  type Props = {
    statement: SyncStatement;
    cardName: string;
    onclose: () => void;
  };

  let { statement, cardName, onclose }: Props = $props();

  type Mode = "full" | "part";
  let mode = $state<Mode>("full");
  let amountText = $state("");
  let error = $state<string | null>(null);
  let isSaving = $state(false);

  const owed: number = $derived(outstandingMinor(statement));
  const isPaid: boolean = $derived(owed === 0);

  async function onSubmit(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    if (isSaving || isPaid) return;
    isSaving = true;
    error = null;
    try {
      if (mode === "full") {
        if (await markBillPaid(statement)) onclose();
        return;
      }
      const amountMinor: number | null = parseRupeesToMinor(amountText);
      const problem: string | null = partPaymentError(amountMinor, owed);
      if (problem !== null || amountMinor === null) {
        error = problem ?? "Enter an amount above ₹0.";
        return;
      }
      if (await recordPartPayment(statement, amountMinor)) onclose();
    } finally {
      isSaving = false;
    }
  }
</script>

<SidePanel open title="Record a payment" {onclose}>
  <form id="payment-form" class="form" onsubmit={(event) => void onSubmit(event)} novalidate>
    <p class="summary tabular">
      {cardName}: {formatInrMajor(owed)} still owed of {formatInrMajor(statement.totalDueMinor)}
    </p>
    {#if statement.minimumDueMinor !== null}
      <p class="helper tabular">Minimum due {formatInrMajor(statement.minimumDueMinor)}</p>
    {/if}
    <Segmented
      label="Payment type"
      value={mode}
      options={[
        { value: "full", label: "Full amount" },
        { value: "part", label: "Part amount" },
      ]}
      onchange={(next: Mode) => (mode = next)}
    />
    {#if mode === "part"}
      <Field label="Amount paid" prefix="₹" inputmode="decimal" bind:value={amountText} helper="Up to {formatInrMajor(owed)}. Recorded here; it does not pay the bank." error={error ?? undefined} />
    {:else}
      <p class="helper">Marks the whole bill as paid here. It does not pay the bank.</p>
    {/if}
    {#if isPaid}
      <p class="helper">Nothing is owed on this bill.</p>
    {/if}
  </form>

  {#snippet footer()}
    <Button variant="secondary" size="m" onclick={onclose}>Cancel</Button>
    <Button type="submit" form="payment-form" size="m" loading={isSaving} disabled={isPaid}>
      {mode === "full" ? "Mark as paid" : "Record part payment"}
    </Button>
  {/snippet}
</SidePanel>

<style>
  .form {
    display: grid;
    gap: var(--space-16);
    padding: var(--space-8) 0 var(--space-16);
  }

  .summary {
    margin: 0;
    font: var(--v3-type-body-l);
  }

  .helper {
    margin: 0;
    color: var(--v3-text-3);
    font: var(--v3-type-body-s);
  }
</style>
