<script lang="ts">
  import { accountNeedsApproval } from "../accounts/accountSetup";
  import { buildCardStack, type CardStackRow } from "../analytics/cardMetrics";
  import { outstandingMinor } from "../analytics/paymentMath";
  import { cardLookOf } from "../accounts/cardLook";
  import { formatDateOnly, formatInrMajor, formatInrWhole } from "../format/money";
  import { navigate } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import type { SyncAccount, SyncStatement } from "../api/types";
  import AccountActivity from "./accounts/AccountActivity.svelte";
  import AccountFormPanel from "./accounts/AccountFormPanel.svelte";
  import AccountSettings from "./accounts/AccountSettings.svelte";
  import CardArt from "./accounts/CardArt.svelte";
  import CardPaymentsTab from "./accounts/CardPaymentsTab.svelte";
  import RecordPaymentPanel from "./accounts/RecordPaymentPanel.svelte";
  import Button from "./ds/Button.svelte";
  import Dialog from "./ds/Dialog.svelte";
  import EmptyState from "./ds/EmptyState.svelte";
  import PageHeader from "./ds/PageHeader.svelte";
  import Segmented from "./ds/Segmented.svelte";

  type Props = {
    accountId: string;
  };

  let { accountId }: Props = $props();

  type Tab = "spends" | "payments" | "card" | "in-out" | "account";

  const account: SyncAccount | null = $derived(ledger.accounts.get(accountId) ?? null);
  const isCard: boolean = $derived(account?.kind === "CREDIT_CARD");
  const needsApproval: boolean = $derived(account !== null && accountNeedsApproval(account));
  const isArchived: boolean = $derived(account?.isArchived === true);

  const tabOptions: readonly { value: Tab; label: string }[] = $derived(
    isCard
      ? [
          { value: "spends", label: "Spends" },
          { value: "payments", label: "Payments" },
          { value: "card", label: "Card" },
        ]
      : [
          { value: "spends", label: "Spends" },
          { value: "in-out", label: "In and out" },
          { value: "account", label: "Account" },
        ],
  );

  let tab = $state<Tab>("spends");
  $effect(() => {
    accountId;
    tab = "spends";
  });

  const stackRow: CardStackRow | null = $derived.by(() => {
    if (account === null || account.deletedAtEpochMs !== null) return null;
    return buildCardStack([account], ledger.activeStatements, ledger.activeRows)[0] ?? null;
  });

  const nextBill: SyncStatement | null = $derived.by(() => {
    if (account === null) return null;
    const open: SyncStatement[] = ledger.activeStatements
      .filter((statement) => statement.accountId === account.id && outstandingMinor(statement) > 0)
      .sort((a, b) => a.dueDateEpochMs - b.dueDateEpochMs);
    return open[0] ?? null;
  });

  const monthName: string = new Date().toLocaleString("en-IN", { month: "long", timeZone: "Asia/Kolkata" });

  const subtitle: string = $derived.by(() => {
    if (account === null) return "";
    const parts: string[] = [];
    parts.push(account.kind === "CREDIT_CARD" ? "Credit card" : account.kind === "DEBIT_CARD" ? "Debit card" : "Bank account");
    if (account.bankCode) parts.push(account.bankCode);
    if (account.lastDigits) parts.push(`••••${account.lastDigits}`);
    return parts.join(" · ");
  });

  let paying = $state<SyncStatement | null>(null);
  let approving = $state(false);
  let editing = $state(false);
  let confirmReject = $state(false);
  let isRejecting = $state(false);

  async function rejectCard(): Promise<void> {
    if (account === null || isRejecting) return;
    isRejecting = true;
    try {
      await ledger.rejectAccount(account.id);
      confirmReject = false;
      navigate({ name: "cards" });
    } finally {
      isRejecting = false;
    }
  }
</script>

{#if account === null || account.deletedAtEpochMs !== null}
  <EmptyState title="Card not found" body="This account is missing or was removed. Refresh after syncing from the phone.">
    {#snippet actions()}
      <Button variant="secondary" size="m" onclick={() => navigate({ name: "cards" })}>Back to accounts</Button>
    {/snippet}
  </EmptyState>
{:else}
  <div class="page">
    <a class="back" href="#/cards">← Accounts</a>
    <PageHeader title={account.displayName} sub={subtitle} />

    {#if needsApproval}
      <div class="banner" role="status">
        <p class="banner-copy">New from a bank alert. Approve it before its spends count here.</p>
        <div class="banner-actions">
          <Button size="m" onclick={() => (approving = true)}>Approve</Button>
          <Button variant="ghost" size="m" onclick={() => (confirmReject = true)}>Not mine</Button>
        </div>
      </div>
    {:else if isArchived}
      <div class="banner" role="status">
        <p class="banner-copy">This account is archived. Its spends still count.</p>
        <div class="banner-actions">
          <Button variant="secondary" size="m" onclick={() => (editing = true)}>Restore</Button>
        </div>
      </div>
    {/if}

    <div class="layout">
      <section class="hero" aria-labelledby="hero-title">
        <h2 id="hero-title" class="sr-only">Summary</h2>
        <div class="art">
          <CardArt
            look={cardLookOf(account.colorHex, account.id)}
            name={account.displayName}
            digits={account.lastDigits}
            bankCode={account.bankCode}
            isCard={isCard}
          />
        </div>

        <div class="amount-block">
          {#if isCard}
            {#if nextBill !== null}
              <p class="amount tabular">{formatInrWhole(outstandingMinor(nextBill))}</p>
              <p class="line">Due {formatDateOnly(nextBill.dueDateEpochMs)}</p>
              {#if nextBill.minimumDueMinor !== null}
                <p class="line tabular">Minimum {formatInrMajor(nextBill.minimumDueMinor)}</p>
              {/if}
            {:else}
              <p class="amount">No bill due</p>
              <p class="line">Every bill you have is paid or not yet due.</p>
            {/if}
            {#if stackRow !== null && stackRow.availableMinor !== null && account.creditLimitMinor !== null}
              <p class="line tabular">{formatInrWhole(stackRow.availableMinor)} free of {formatInrWhole(account.creditLimitMinor)}</p>
            {/if}
          {:else}
            <p class="amount tabular">{formatInrWhole(stackRow?.spendMtdMinor ?? 0)}</p>
            <p class="line">Spent in {monthName}</p>
          {/if}
        </div>

        <div class="hero-actions">
          {#if isCard && nextBill !== null}
            <Button size="l" onclick={() => (paying = nextBill)}>Record payment</Button>
          {/if}
          <Button variant={isCard && nextBill !== null ? "secondary" : "primary"} size="l" onclick={() => (editing = true)}>
            {isCard ? "Edit card" : "Edit account"}
          </Button>
          <Button variant="ghost" size="m" onclick={() => navigate({ name: "import" })}>Import statement</Button>
          <p class="fine">Recording a payment here does not pay the bank.</p>
        </div>
      </section>

      <section class="main" aria-label="Account details">
        <Segmented label="Account section" options={tabOptions} value={tab} onchange={(next: Tab) => (tab = next)} />
        {#key account.id}
          <div class="tab-body">
            {#if tab === "spends"}
              <AccountActivity {account} view="spends" />
            {:else if tab === "payments" && isCard}
              <CardPaymentsTab {account} />
            {:else if tab === "in-out" && !isCard}
              <AccountActivity {account} view="in-out" />
            {:else}
              <AccountSettings {account} />
            {/if}
          </div>
        {/key}
      </section>
    </div>
  </div>

  {#if paying !== null}
    <RecordPaymentPanel statement={paying} cardName={account.displayName} onclose={() => (paying = null)} />
  {/if}
  {#if approving || editing}
    <AccountFormPanel
      mode={approving ? "approve" : "edit"}
      {account}
      onclose={() => {
        approving = false;
        editing = false;
      }}
      onreject={() => {
        approving = false;
        confirmReject = true;
      }}
    />
  {/if}
  <Dialog open={confirmReject} title="Not your card?" onclose={() => (confirmReject = false)}>
    <p>{account.displayName} will be removed from this list. Its alerts will not count as spends. You can add it back later from a bank alert.</p>
    {#snippet actions()}
      <Button variant="secondary" size="m" onclick={() => (confirmReject = false)}>Keep it</Button>
      <Button variant="danger" size="m" loading={isRejecting} onclick={() => void rejectCard()}>Remove</Button>
    {/snippet}
  </Dialog>
{/if}

<style>
  .page {
    display: grid;
    gap: var(--space-16);
  }

  .back {
    color: var(--v3-text-2);
    font: var(--v3-type-label-m);
    text-decoration: none;
    justify-self: start;
  }

  .banner {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-12);
    padding: var(--space-16) var(--space-20);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-lg);
    background: var(--v3-surface-2);
  }

  .banner-copy {
    margin: 0;
    font: var(--v3-type-body-m);
  }

  .banner-actions {
    display: flex;
    gap: var(--space-8);
  }

  .layout {
    display: grid;
    grid-template-columns: minmax(240px, 300px) minmax(0, 1fr);
    gap: var(--space-24);
    align-items: start;
  }

  .hero {
    display: grid;
    gap: var(--space-16);
    padding: var(--space-20);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-xl);
    background: var(--v3-surface-1);
  }

  .art {
    width: min(212px, 100%);
    aspect-ratio: 220 / 350;
  }

  .amount-block {
    display: grid;
    gap: var(--space-4);
  }

  .amount,
  .line,
  .fine {
    margin: 0;
  }

  .amount {
    font: var(--v3-type-amount-l);
  }

  .line {
    font: var(--v3-type-body-m);
    color: var(--v3-text-2);
  }

  .fine {
    color: var(--v3-text-3);
    font: var(--v3-type-body-s);
  }

  .hero-actions {
    display: grid;
    gap: var(--space-8);
  }

  .main {
    display: grid;
    gap: var(--space-16);
    min-width: 0;
  }

  @media (max-width: 760px) {
    .layout {
      grid-template-columns: minmax(0, 1fr);
    }
  }

  .sr-only {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip: rect(0 0 0 0);
  }
</style>
