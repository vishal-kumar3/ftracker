<script lang="ts">
  import { previewVpa } from "../../api/parity/payees";
  import { ledger } from "../../store/ledger.svelte";
  import { inbox, type PayeeTarget } from "../../inbox/inbox.svelte";
  import { plural } from "../../inbox/inboxLogic";
  import { ownUpiAccounts } from "../../organise/payeeEdits";
  import { formatInrWhole } from "../../format/money";
  import { parseRupeesToMinor } from "../../format/parseAmount";
  import Button from "../ds/Button.svelte";
  import Dialog from "../ds/Dialog.svelte";
  import Field from "../ds/Field.svelte";
  import Segmented from "../ds/Segmented.svelte";
  import Switch from "../ds/Switch.svelte";
  import EditApprovePanel from "./EditApprovePanel.svelte";
  import BankMessagePanel from "./BankMessagePanel.svelte";
  import TeachPanel from "./TeachPanel.svelte";
  import InboxSettings from "./InboxSettings.svelte";

  let limitText: string = $state("");
  let limitError: string | null = $state(null);
  let accountId: string = $state("");
  let rememberAlias: boolean = $state(true);
  let payeeQuery: string = $state("");
  let payeeChoice: string = $state("");
  let newName: string = $state("");
  let newKind: "PERSON" | "MERCHANT" = $state("MERCHANT");
  let applyToPast: boolean = $state(true);
  let payeeError: string | null = $state(null);
  let seenText: string | null = $state(null);
  let linking: boolean = $state(false);

  const prompt = $derived(inbox.prompt);
  const approvedAccounts = $derived(ledger.approvedAccounts);
  const ownAccounts = $derived(ownUpiAccounts(ledger.activeAccounts));
  const matchingPayees = $derived(
    ledger.counterparties
      .filter((row) => row.deletedAtEpochMs === null && row.displayName.toLowerCase().includes(payeeQuery.trim().toLowerCase()))
      .slice(0, 8),
  );

  $effect(() => {
    if (prompt?.kind === "limit") {
      limitText = "";
      limitError = null;
    }
    if (prompt?.kind === "account") {
      accountId = prompt.item.accountId ?? approvedAccounts[0]?.id ?? "";
      rememberAlias = true;
    }
    if (prompt?.kind === "payee") {
      payeeQuery = "";
      payeeChoice = "";
      newName = prompt.item.merchantName ?? "";
      payeeError = null;
      seenText = null;
      loadSeen(prompt.item.payeeVpa ?? prompt.item.payerVpa);
    }
  });

  function loadSeen(vpa: string | null): void {
    const session = ledger.session;
    if (session === null || vpa === null) return;
    previewVpa(session, vpa)
      .then((preview) => {
        if (preview.pastCount > 0) {
          seenText = `Seen on ${plural(preview.pastCount, "past row")}${preview.seenAs ? ` as “${preview.seenAs}”` : ""}. Linking fills the name on past and future spends.`;
        }
      })
      .catch(() => undefined);
  }

  function submitLimit(): void {
    const minor: number | null = parseRupeesToMinor(limitText);
    if (minor === null) {
      limitError = "Enter the card's credit limit in rupees, like 3,00,000.";
      return;
    }
    inbox.answerLimit(minor);
  }

  async function submitPayee(): Promise<void> {
    if (prompt?.kind !== "payee") return;
    let target: PayeeTarget | null = null;
    if (payeeChoice.startsWith("own:")) {
      const account = ownAccounts.find((row) => row.id === payeeChoice.slice(4));
      if (account) target = { kind: "own", accountId: account.id, name: account.displayName };
    } else if (payeeChoice !== "") {
      const existing = ledger.counterparties.find((row) => row.id === payeeChoice);
      if (existing) target = { kind: "existing", payeeId: existing.id, name: existing.displayName };
    } else if (newName.trim() !== "") {
      target = { kind: "new", name: newName.trim(), payeeKind: newKind };
    }
    if (target === null) {
      payeeError = "Pick a contact or merchant, or type a name.";
      return;
    }
    payeeError = null;
    linking = true;
    await inbox.linkUpi(prompt.item, target, applyToPast);
    linking = false;
  }

  function submitAccount(): void {
    if (accountId === "") return;
    inbox.answerAccount({ accountId, rememberAlias });
  }
</script>

{#if prompt?.kind === "limit"}
  <Dialog open title="Add a limit to approve" onclose={() => inbox.close()}>
    <p class="text-body-m">
      {prompt.accountName} needs its credit limit before {prompt.rowCount > 1 ? `${prompt.rowCount} spends` : "this spend"} can be filed. Nothing is filed until you save.
    </p>
    <Field label="Credit limit" bind:value={limitText} prefix="₹" inputmode="decimal" placeholder="3,00,000" error={limitError ?? undefined} />
    {#snippet actions()}
      <Button variant="secondary" size="m" onclick={() => inbox.close()}>Cancel</Button>
      <Button variant="primary" size="m" onclick={submitLimit}>Save and approve</Button>
    {/snippet}
  </Dialog>
{:else if prompt?.kind === "account"}
  <Dialog open title="Which account is this?" onclose={() => inbox.close()}>
    <p class="text-body-m">
      The alert is for {prompt.item.instrumentLastDigits ? `••${prompt.item.instrumentLastDigits}` : "a card we do not have yet"}. Pick the account it belongs to.
    </p>
    <fieldset class="radios">
      <legend class="text-label-m">Account</legend>
      {#each approvedAccounts as account (account.id)}
        <label class="radio">
          <input type="radio" name="inbox-account" value={account.id} bind:group={accountId} />
          <span class="text-body-m">{account.displayName}{account.lastDigits ? ` ••${account.lastDigits}` : ""}</span>
        </label>
      {/each}
    </fieldset>
    {#if prompt.item.instrumentLastDigits}
      <Switch bind:checked={rememberAlias} label={`Remember ••${prompt.item.instrumentLastDigits}`} labelVisible />
    {/if}
    {#snippet actions()}
      <Button variant="secondary" size="m" onclick={() => inbox.close()}>Cancel</Button>
      <Button variant="primary" size="m" disabled={accountId === ""} onclick={submitAccount}>Use this account</Button>
    {/snippet}
  </Dialog>
{:else if prompt?.kind === "payee"}
  <Dialog open title={`Who is ${prompt.item.payeeVpa ?? prompt.item.payerVpa ?? "this UPI ID"}?`} onclose={() => inbox.close()}>
    <p class="text-body-m">{seenText ?? "Linking fills the name on past and future spends."}</p>
    <Field label="Find a contact or merchant" bind:value={payeeQuery} type="search" placeholder="Search" />
    <ul class="choices" aria-label="Existing payees">
      {#each matchingPayees as payee (payee.id)}
        <li>
          <label class="radio">
            <input type="radio" name="inbox-payee" value={payee.id} bind:group={payeeChoice} />
            <span class="text-body-m">{payee.displayName}</span>
          </label>
        </li>
      {/each}
      {#each ownAccounts as account (account.id)}
        <li>
          <label class="radio">
            <input type="radio" name="inbox-payee" value={`own:${account.id}`} bind:group={payeeChoice} />
            <span class="text-body-m">This is me: {account.displayName}</span>
          </label>
        </li>
      {/each}
      <li>
        <label class="radio">
          <input type="radio" name="inbox-payee" value="" bind:group={payeeChoice} />
          <span class="text-body-m">+ New contact or merchant</span>
        </label>
      </li>
    </ul>
    {#if payeeChoice === ""}
      <Field label="Name" bind:value={newName} placeholder="Name it" />
      <Segmented
        label="Kind"
        options={[
          { value: "MERCHANT", label: "Merchant" },
          { value: "PERSON", label: "Contact" },
        ]}
        value={newKind}
        onchange={(next) => (newKind = next === "PERSON" ? "PERSON" : "MERCHANT")}
      />
    {/if}
    <Switch bind:checked={applyToPast} label="Apply the name to past spends" labelVisible />
    {#if payeeError}<p class="error text-body-s" role="alert">{payeeError}</p>{/if}
    {#snippet actions()}
      <Button variant="secondary" size="m" onclick={() => inbox.close()}>Not now</Button>
      <Button variant="primary" size="m" loading={linking} onclick={() => void submitPayee()}>Link</Button>
    {/snippet}
  </Dialog>
{:else if prompt?.kind === "similar"}
  <Dialog open title={`Apply ${prompt.name} to ${prompt.count} similar?`} onclose={() => inbox.close()}>
    <p class="text-body-m">
      Other past spends with this payee can take the same name and category. Nothing else changes.
    </p>
    {#snippet actions()}
      <Button variant="secondary" size="m" onclick={() => inbox.close()}>Not now</Button>
      <Button variant="primary" size="m" onclick={() => void inbox.applySimilar(prompt.payeeId)}>
        Apply to {prompt.count} similar
      </Button>
    {/snippet}
  </Dialog>
{:else if prompt?.kind === "discard"}
  <Dialog open title={`Discard ${plural(prompt.items.length, "spend")}?`} onclose={() => inbox.close()}>
    <p class="text-body-m">
      They leave the Inbox and do not count in your spends. You can undo for 5 seconds after.
    </p>
    <p class="text-body-s">Total {formatInrWhole(prompt.items.reduce((sum, row) => sum + (row.amountMinor ?? 0), 0))}</p>
    {#snippet actions()}
      <Button variant="secondary" size="m" onclick={() => inbox.close()}>Cancel</Button>
      <Button
        variant="danger"
        size="m"
        onclick={() => {
          const items = prompt.items;
          inbox.close();
          void inbox.discard(items);
        }}
      >
        Discard {prompt.items.length}
      </Button>
    {/snippet}
  </Dialog>
{:else if prompt?.kind === "clear"}
  <Dialog open title="Clear the Inbox?" onclose={() => inbox.close()}>
    <p class="text-body-m">
      This removes every alert in the Inbox, including the ones we could not read. It cannot be undone.
    </p>
    {#snippet actions()}
      <Button variant="secondary" size="m" onclick={() => inbox.close()}>Cancel</Button>
      <Button variant="danger" size="m" onclick={() => void inbox.clearAll()}>Clear Inbox</Button>
    {/snippet}
  </Dialog>
{:else if prompt?.kind === "keys"}
  <Dialog open title="Keyboard shortcuts" onclose={() => inbox.close()}>
    <p class="text-body-m">These work on the card view.</p>
    <ul class="choices text-body-m">
      <li><kbd>A</kbd> Approve, or keep both for a possible duplicate</li>
      <li><kbd>D</kbd> Discard</li>
      <li><kbd>E</kbd> Edit, then approve</li>
      <li><kbd>B</kbd> Bank message</li>
      <li><kbd>1</kbd>–<kbd>3</kbd> Pick a category, <kbd>M</kbd> more categories</li>
      <li><kbd>J</kbd> <kbd>K</kbd> Next and previous</li>
      <li><kbd>Z</kbd> Undo</li>
      <li><kbd>?</kbd> This help</li>
    </ul>
  </Dialog>
{:else if prompt?.kind === "edit"}
  <!-- Keyed on the version so a conflict refills the form with the phone's values. -->
  {#key prompt.item.updatedAtEpochMs}
    <EditApprovePanel item={prompt.item} />
  {/key}
{:else if prompt?.kind === "bank"}
  <BankMessagePanel item={prompt.item} />
{:else if prompt?.kind === "teach"}
  <TeachPanel alert={prompt.alert} />
{:else if prompt?.kind === "options" || prompt?.kind === "filters"}
  <InboxSettings kind={prompt.kind} />
{/if}

<style>
  .radios,
  .choices {
    display: grid;
    gap: var(--space-4);
    margin: 0;
    padding: 0;
    border: 0;
    list-style: none;
  }

  .radio {
    display: flex;
    gap: var(--space-12);
    align-items: center;
    min-height: var(--size-touch-min);
    cursor: pointer;
  }

  .radio input {
    width: 1.1rem;
    height: 1.1rem;
    accent-color: var(--c-accent-default);
  }

  .error {
    margin: 0;
    color: var(--c-status-overdue);
  }
</style>
