<script lang="ts">
  import { reopenBill, markBillPaid } from "../../accounts/accountActions";
  import { outstandingMinor } from "../../analytics/paymentMath";
  import type { ParityStatement } from "../../api/parity/bills";
  import type { SyncAccount, SyncStatement } from "../../api/types";
  import { formatDateOnly, formatInrMajor } from "../../format/money";
  import { ledger } from "../../store/ledger.svelte";
  import Button from "../ds/Button.svelte";
  import EmptyState from "../ds/EmptyState.svelte";
  import Pill from "../ds/Pill.svelte";
  import RecordPaymentPanel from "./RecordPaymentPanel.svelte";
  import type { StatusTone } from "../ds/logic";

  type Props = {
    account: SyncAccount;
  };

  let { account }: Props = $props();

  const statements: ParityStatement[] = $derived(
    ledger.activeStatements
      .filter((statement) => statement.accountId === account.id)
      .sort((a, b) => b.dueDateEpochMs - a.dueDateEpochMs) as ParityStatement[],
  );

  let paying = $state<SyncStatement | null>(null);

  function billState(statement: SyncStatement): { label: string; tone: StatusTone } {
    const owed: number = outstandingMinor(statement);
    if (owed === 0 || statement.status === "PAID") return { label: "Paid", tone: "credit" };
    if (statement.paidMinor > 0) return { label: "Part paid", tone: "accent" };
    if (statement.status === "OVERDUE") return { label: "Overdue", tone: "overdue" };
    return { label: "Nothing paid yet", tone: "warning" };
  }
</script>

{#if statements.length === 0}
  <EmptyState title="No bills on this card yet" body="Import a statement or wait for a bank alert. Bills appear here." />
{:else}
  <ul class="bills">
    {#each statements as statement (statement.id)}
      {@const state = billState(statement)}
      {@const owed = outstandingMinor(statement)}
      <li class="bill">
        <div class="head">
          <div>
            <p class="title">Due {formatDateOnly(statement.dueDateEpochMs)}</p>
            <p class="helper tabular">
              {statement.statementDateEpochMs ? `Statement ${formatDateOnly(statement.statementDateEpochMs)}` : "Statement date not set"}
            </p>
          </div>
          <Pill tone={state.tone} label={state.label} />
        </div>
        <dl class="amounts">
          <div><dt>Total due</dt><dd class="tabular">{formatInrMajor(statement.totalDueMinor)}</dd></div>
          <div><dt>Paid here</dt><dd class="tabular">{formatInrMajor(statement.paidMinor)}</dd></div>
          <div><dt>Still owed</dt><dd class="tabular">{formatInrMajor(owed)}</dd></div>
          {#if statement.minimumDueMinor !== null}
            <div><dt>Minimum</dt><dd class="tabular">{formatInrMajor(statement.minimumDueMinor)}</dd></div>
          {/if}
        </dl>
        {#if statement.handPayments && statement.handPayments.length > 0}
          <div class="hands">
            <p class="helper">On this bill</p>
            <ul>
              {#each statement.handPayments as payment (payment.id)}
                <li class="tabular">Recorded here {formatDateOnly(payment.recordedAtEpochMs)}: {formatInrMajor(payment.amountMinor)}</li>
              {/each}
            </ul>
          </div>
        {/if}
        <div class="actions">
          {#if owed > 0}
            <Button size="m" onclick={() => (paying = statement)}>Record payment</Button>
            <Button variant="secondary" size="m" onclick={() => void markBillPaid(statement)}>Mark paid</Button>
          {:else if statement.paidMinor > 0 || statement.status === "PAID"}
            <Button variant="secondary" size="m" onclick={() => void reopenBill(statement)}>Mark unpaid again</Button>
          {/if}
        </div>
      </li>
    {/each}
  </ul>
{/if}

{#if paying !== null}
  <RecordPaymentPanel statement={paying} cardName={account.displayName} onclose={() => (paying = null)} />
{/if}

<style>
  .bills {
    display: grid;
    gap: var(--space-16);
    margin: 0;
    padding: 0;
    list-style: none;
  }

  .bill {
    display: grid;
    gap: var(--space-12);
    padding: var(--space-20);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-lg);
    background: var(--v3-surface-1);
  }

  .head,
  .actions {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-12);
  }

  .title,
  .helper {
    margin: 0;
  }

  .title {
    font: var(--v3-type-title-m);
  }

  .helper {
    color: var(--v3-text-3);
    font: var(--v3-type-body-s);
  }

  .amounts {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(130px, 1fr));
    gap: var(--space-12);
    margin: 0;
  }

  .amounts div {
    display: grid;
    gap: var(--space-4);
  }

  .amounts dt {
    color: var(--v3-text-3);
    font: var(--v3-type-label-s);
  }

  .amounts dd {
    margin: 0;
    font: var(--v3-type-body-l);
  }

  .hands ul {
    margin: var(--space-4) 0 0;
    padding-left: var(--space-16);
    font: var(--v3-type-body-s);
  }
</style>
