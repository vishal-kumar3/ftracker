<script lang="ts">
  import { addExtraIdentifier, loadExtraIdentifiers, removeExtraIdentifier, setOwnAccountFlag } from "../../accounts/accountActions";
  import type { AccountIdentifier, ParityAccount } from "../../api/parity/accounts";
  import { DEFAULT_UTILIZATION_TARGET_PERCENT } from "../../analytics/cardMetrics";
  import { formatInrWhole } from "../../format/money";
  import type { SyncAccount } from "../../api/types";
  import { ledger } from "../../store/ledger.svelte";
  import AccountFormPanel from "./AccountFormPanel.svelte";
  import MergeCardPanel from "./MergeCardPanel.svelte";
  import PointsSection from "./PointsSection.svelte";
  import Button from "../ds/Button.svelte";
  import Field from "../ds/Field.svelte";
  import Switch from "../ds/Switch.svelte";

  type Props = {
    account: SyncAccount;
  };

  let { account }: Props = $props();

  const isCard: boolean = $derived(account.kind === "CREDIT_CARD");
  const isOwn: boolean = $derived((account as ParityAccount).isOwnAccount ?? true);
  const usageText: string = $derived(
    account.utilizationTargetPercent === undefined
      ? `Default (${DEFAULT_UTILIZATION_TARGET_PERCENT}%)`
      : account.utilizationTargetPercent === 0
        ? "Off"
        : `${account.utilizationTargetPercent}% of the limit`,
  );
  const mergeCandidates: SyncAccount[] = $derived(
    ledger.activeAccounts.filter(
      (other) => other.id !== account.id && other.kind === account.kind && other.isApproved && !other.isArchived,
    ),
  );

  let identifiers = $state<AccountIdentifier[]>([]);
  let idBank = $state("");
  let idDigits = $state("");
  let idError = $state<string | null>(null);
  let showEdit = $state(false);
  let showMerge = $state(false);

  $effect(() => {
    void ledger.lastSyncedAtEpochMs;
    const accountId: string = account.id;
    void loadExtraIdentifiers(accountId).then((items) => {
      if (accountId === account.id && items !== null) identifiers = items;
    });
  });

  async function onOwnChange(checked: boolean): Promise<void> {
    await setOwnAccountFlag(account, checked);
  }

  async function onAddIdentifier(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    const bank: string = idBank.trim().toUpperCase();
    const digits: string = idDigits.trim();
    if (bank === "" || !/^[0-9]{3,4}$/.test(digits)) {
      idError = "Enter the bank and the 3 or 4 digits the alerts use.";
      return;
    }
    idError = null;
    const items: AccountIdentifier[] | null = await addExtraIdentifier(account, bank, digits);
    if (items !== null) {
      identifiers = items;
      idBank = "";
      idDigits = "";
    }
  }

  async function onRemoveIdentifier(identifier: AccountIdentifier): Promise<void> {
    await removeExtraIdentifier(account, identifier);
  }

</script>

<div class="settings">
  <section class="block" aria-labelledby="details-title">
    <div class="head">
      <h3 id="details-title">Details</h3>
      <Button variant="secondary" size="m" onclick={() => (showEdit = true)}>Edit details</Button>
    </div>
    <dl class="facts">
      <div><dt>Bank</dt><dd>{account.bankCode ?? "Not set"}</dd></div>
      <div><dt>Last digits</dt><dd class="tabular">{account.lastDigits ? `••••${account.lastDigits}` : "Not set"}</dd></div>
      {#if isCard}
        <div><dt>Credit limit</dt><dd class="tabular">{account.creditLimitMinor === null ? "Not set" : formatInrWhole(account.creditLimitMinor)}</dd></div>
        <div><dt>Bill day</dt><dd class="tabular">{account.statementDay == null ? "Not set" : `Day ${account.statementDay}`}</dd></div>
        <div><dt>Usage target</dt><dd>{usageText}</dd></div>
      {/if}
    </dl>
  </section>

  <section class="block" aria-labelledby="own-title">
    <div class="row">
      <div>
        <h3 id="own-title">My own account</h3>
        <p class="helper">Money moved to or from this account is not spend. Turn off if it is a real payee.</p>
      </div>
      <Switch label="My own account" checked={isOwn} onchange={(checked: boolean) => void onOwnChange(checked)} />
    </div>
  </section>

  {#if isCard}
    <section class="block" aria-labelledby="points-title">
      <h3 id="points-title">Reward points</h3>
      <PointsSection {account} />
    </section>
  {/if}

  <section class="block" aria-labelledby="ids-title">
    <h3 id="ids-title">How alerts find this {isCard ? "card" : "account"}</h3>
    <p class="helper">Add another bank and digits this issuer uses for the same {isCard ? "card" : "account"}.</p>
    {#if identifiers.length === 0}
      <p class="helper">No extra numbers yet.</p>
    {:else}
      <ul class="ids">
        {#each identifiers as identifier (identifier.id)}
          <li>
            <span class="tabular">{identifier.bankCode} ••{identifier.digits}</span>
            <Button variant="ghost" size="m" onclick={() => void onRemoveIdentifier(identifier)}>Remove</Button>
          </li>
        {/each}
      </ul>
    {/if}
    <form class="id-form" onsubmit={(event) => void onAddIdentifier(event)} novalidate>
      <Field label="Bank" bind:value={idBank} />
      <Field label="Digits" inputmode="numeric" bind:value={idDigits} error={idError ?? undefined} />
      <Button type="submit" variant="secondary" size="m">Add number</Button>
    </form>
  </section>

  {#if isCard}
    <section class="block" aria-labelledby="merge-title">
      <div class="row">
        <div>
          <h3 id="merge-title">Merge with another card</h3>
          <p class="helper">For a card the phone saw twice. Merging cannot be undone.</p>
        </div>
        <Button variant="secondary" size="m" onclick={() => (showMerge = true)}>Merge cards</Button>
      </div>
    </section>
  {/if}
</div>

{#if showEdit}
  <AccountFormPanel mode="edit" {account} onclose={() => (showEdit = false)} />
{/if}
{#if showMerge}
  <MergeCardPanel source={account} candidates={mergeCandidates} onclose={() => (showMerge = false)} />
{/if}

<style>
  .settings {
    display: grid;
    gap: var(--space-16);
  }

  .block {
    display: grid;
    gap: var(--space-12);
    padding: var(--space-20);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-lg);
    background: var(--v3-surface-1);
  }

  .head,
  .row,
  .ids li {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-12);
  }

  h3 {
    margin: 0;
    font: var(--v3-type-title-m);
  }

  .helper {
    margin: 0;
    color: var(--v3-text-3);
    font: var(--v3-type-body-s);
  }

  .facts {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(160px, 1fr));
    gap: var(--space-12);
    margin: 0;
  }

  .facts div {
    display: grid;
    gap: var(--space-4);
  }

  .facts dt {
    color: var(--v3-text-3);
    font: var(--v3-type-label-s);
  }

  .facts dd {
    margin: 0;
    font: var(--v3-type-body-l);
  }

  .ids {
    display: grid;
    margin: 0;
    padding: 0;
    list-style: none;
  }

  .ids li {
    padding: var(--space-8) 0;
    border-bottom: 1px solid var(--v3-line-soft);
  }

  .id-form {
    display: grid;
    grid-template-columns: 1fr 1fr auto;
    align-items: end;
    gap: var(--space-12);
  }

  @media (max-width: 480px) {
    .id-form {
      grid-template-columns: 1fr;
    }
  }
</style>
