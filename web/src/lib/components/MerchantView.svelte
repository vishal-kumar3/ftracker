<script lang="ts">
  import { formatDateOnly } from "../format/money";
  import { catalogOptions, labelCategory } from "../categories";
  import { fetchPayee, previewVpa, type Payee } from "../api/parity/payees";
  import type { Session } from "../api/syncClient";
  import type { SyncCounterpartyIdentifier } from "../api/types";
  import { actionMessage, forgetIdentifiers, joinPayee, linkUpi, renamePayee, setPayeeAutoFile, setPayeeDefaultCategory, splitPayee, type UndoAction } from "../organise/actions";
  import { isEditablePayee, joinTargets, merchantLabelOf, payeeNameError, payeeStats, splitError, upiIdError } from "../organise/payeeEdits";
  import { usualCategoryId } from "../organise/ruleEdits";
  import { navigate, hrefFor } from "../router";
  import { ledger } from "../store/ledger.svelte";
  import { organise } from "../store/organise.svelte";
  import Button from "./ds/Button.svelte";
  import Dialog from "./ds/Dialog.svelte";
  import EmptyState from "./ds/EmptyState.svelte";
  import Field from "./ds/Field.svelte";
  import PageHeader from "./ds/PageHeader.svelte";
  import Select from "./ds/Select.svelte";
  import SpendRow from "./ds/SpendRow.svelte";
  import Switch from "./ds/Switch.svelte";

  type Props = {
    counterpartyId: string;
  };

  type OpenDialog = "rename" | "join" | "split" | "link" | "category" | "forget" | null;

  let { counterpartyId }: Props = $props();

  let dialog: OpenDialog = $state(null);
  let text: string = $state("");
  let choice: string = $state("");
  let picked: string[] = $state([]);
  let applyToPast: boolean = $state(true);
  let pastHint: string | null = $state(null);
  let message: string | null = $state(null);
  let busy: boolean = $state(false);
  let autoFileBusy: boolean = $state(false);

  const payee = $derived(ledger.counterparties.find((row) => row.id === counterpartyId && row.deletedAtEpochMs === null) ?? null);
  let detail: Payee | null = $state(null);
  const current: Payee | null = $derived(currentDetail());
  const editable: boolean = $derived(payee !== null && isEditablePayee(payee));
  const session = $derived(ledger.session);
  const usual: string | null = $derived(
    payee === null ? null : (current?.categoryId ?? usualCategoryId(payee, organise.rules)),
  );

  function currentDetail(): Payee | null {
    return detail !== null && detail.id === counterpartyId ? detail : null;
  }

  $effect(() => {
    const active: Session | null = ledger.session;
    void ledger.lastSyncedAtEpochMs;
    if (active === null) {
      return;
    }
    let cancelled: boolean = false;
    fetchPayee(active, counterpartyId)
      .then((row: Payee) => {
        if (!cancelled) detail = row;
      })
      .catch(() => {
        if (!cancelled) detail = null;
      });
    return () => {
      cancelled = true;
    };
  });
  const stats = $derived(payee === null ? null : payeeStats(ledger.activeRows, payee.id, new Date()));
  const spends = $derived(
    ledger.activeRows.filter((row) => row.counterpartyId === counterpartyId).slice(0, 20),
  );
  const targets = $derived(payee === null ? [] : joinTargets(ledger.counterparties, payee.id));
  const joinOptions = $derived([
    { value: "", label: "Choose a merchant" },
    ...targets.map((row) => ({ value: row.id, label: row.displayName })),
  ]);
  const categoryOptions = $derived([
    { value: "", label: "No default" },
    ...catalogOptions(ledger.categories).map((row) => ({ value: row.id, label: row.label })),
  ]);

  function open(kind: OpenDialog): void {
    if (payee === null) return;
    dialog = kind;
    message = null;
    busy = false;
    pastHint = null;
    applyToPast = true;
    picked = [];
    text = kind === "rename" ? payee.displayName : "";
    choice = kind === "category" ? (usual ?? "") : "";
  }

  function closeDialog(): void {
    dialog = null;
  }

  /** Runs one change; on success shows a toast with Undo when the phone has an Undo for it. */
  async function perform(
    task: () => Promise<UndoAction | null>,
    done: string,
    afterDone?: () => void,
    afterUndo?: () => void,
  ): Promise<void> {
    busy = true;
    message = null;
    try {
      const undo: UndoAction | null = await task();
      dialog = null;
      afterDone?.();
      if (undo === null) {
        ledger.showToast({ message: done });
      } else {
        ledger.showToast({
          message: done,
          actionLabel: "Undo",
          onAction: () => void runUndo(undo, afterUndo),
        });
      }
    } catch (error) {
      message = actionMessage(error);
    } finally {
      busy = false;
    }
  }

  async function runUndo(undo: UndoAction, afterUndo?: () => void): Promise<void> {
    try {
      await undo();
      afterUndo?.();
      ledger.showToast({ message: "Put back" });
    } catch (error) {
      ledger.showToast({ message: actionMessage(error) });
    }
  }

  function submitRename(event: SubmitEvent): void {
    event.preventDefault();
    if (payee === null || session === null) return;
    message = payeeNameError(text);
    if (message !== null) return;
    const name: string = text.trim();
    void perform(() => renamePayee(payee, name), `Renamed to ${name}`);
  }

  function submitJoin(event: SubmitEvent): void {
    event.preventDefault();
    if (payee === null || choice === "") {
      message = "Choose a merchant to join into.";
      return;
    }
    const from: string = payee.id;
    const into: string = choice;
    const intoName: string = ledger.counterparties.find((row) => row.id === into)?.displayName ?? "merchant";
    void perform(
      async () => joinPayee(payee, into),
      `Joined ${payee.displayName} into ${intoName}`,
      () => navigate({ name: "merchant", counterpartyId: into }),
      () => navigate({ name: "merchant", counterpartyId: from }),
    );
  }

  function togglePicked(identifier: SyncCounterpartyIdentifier, checked: boolean): void {
    picked = checked ? [...picked, identifier.id] : picked.filter((id) => id !== identifier.id);
  }

  function submitSplit(event: SubmitEvent): void {
    event.preventDefault();
    if (payee === null) return;
    message = splitError(picked.length, text);
    if (message !== null) return;
    const name: string = text.trim();
    void perform(() => splitPayee(payee, picked, name), `Split off ${name}`);
  }

  function submitLink(event: SubmitEvent): void {
    event.preventDefault();
    if (payee === null || session === null) return;
    message = upiIdError(text);
    if (message !== null) return;
    const vpa: string = text.trim();
    busy = true;
    message = null;
    linkUpi(payee, vpa, applyToPast)
      .then((linked: number) => {
        dialog = null;
        ledger.showToast({ message: `Linked ${vpa}${linked > 0 ? ` to ${linked} spend${linked === 1 ? "" : "s"}` : ""}` });
      })
      .catch((error: unknown) => {
        message = actionMessage(error);
      })
      .finally(() => {
        busy = false;
      });
  }

  async function checkPast(): Promise<void> {
    if (session === null || upiIdError(text) !== null) return;
    try {
      const preview = await previewVpa(session, text.trim());
      pastHint = `${preview.pastCount} past ${preview.pastCount === 1 ? "spend" : "spends"} use this UPI ID.`;
    } catch (error) {
      pastHint = actionMessage(error);
    }
  }

  function submitCategory(event: SubmitEvent): void {
    event.preventDefault();
    if (payee === null || choice === "") {
      message = "Choose a category.";
      return;
    }
    const asked: string = choice;
    busy = true;
    message = null;
    setPayeeDefaultCategory(payee, asked)
      .then((applied: string) => {
        dialog = null;
        ledger.showToast({
          message:
            applied === asked
              ? `${payee.displayName} goes to ${labelCategory(applied, ledger.categories)}`
              : `${payee.displayName} already has a rule for ${labelCategory(applied, ledger.categories)}. Change it in Rules.`,
        });
      })
      .catch((error: unknown) => {
        message = actionMessage(error);
      })
      .finally(() => {
        busy = false;
      });
  }

  function toggleAutoFile(checked: boolean): void {
    if (payee === null) return;
    autoFileBusy = true;
    setPayeeAutoFile(payee, checked)
      .then(() => {
        ledger.showToast({ message: checked ? "Familiar spends will file themselves" : "Familiar spends stay in Inbox" });
      })
      .catch((error: unknown) => {
        ledger.showToast({ message: actionMessage(error) });
      })
      .finally(() => {
        autoFileBusy = false;
      });
  }

  function forgetOne(identifier: SyncCounterpartyIdentifier): void {
    if (payee === null) return;
    void forgetIdentifiers(payee, [identifier.id])
      .then(() => ledger.showToast({ message: `Forgot ${identifier.normalizedValue}` }))
      .catch((error: unknown) => ledger.showToast({ message: actionMessage(error) }));
  }

  function submitForget(): void {
    if (payee === null) return;
    const count: number = payee.identifiers.length;
    void perform(
      () => forgetIdentifiers(payee, null),
      `Forgot ${count} ${count === 1 ? "identifier" : "identifiers"}`,
    );
  }
</script>

{#if payee === null}
  <EmptyState title="Merchant not found" body="It may have been joined or removed on your phone.">
    {#snippet actions()}
      <a class="back" href={hrefFor({ name: "organise", tab: "merchants" })}>Back to merchants</a>
    {/snippet}
  </EmptyState>
{:else}
  <a class="back-link" href={hrefFor({ name: "organise", tab: "merchants" })}>← Merchants</a>
  <PageHeader
    title={payee.displayName}
    sub={`${payee.kind === "PERSON" ? "Person" : "Merchant"} · ${usual === null ? "no usual category" : `usually ${labelCategory(usual, ledger.categories)}`}${stats === null ? "" : ` · ${stats.spendCount} ${stats.spendCount === 1 ? "spend" : "spends"}`}`}
  />

  {#if !editable}
    <p class="notice">This is one of your own accounts. Edit it on the Accounts page.</p>
  {:else}
    <section class="panel actions" aria-label="Change this merchant">
      <Button variant="secondary" size="m" disabled={session === null} onclick={() => open("rename")}>Rename</Button>
      <Button variant="secondary" size="m" disabled={session === null || targets.length === 0} onclick={() => open("join")}>
        Join into…
      </Button>
      <Button variant="secondary" size="m" disabled={session === null || payee.identifiers.length === 0} onclick={() => open("split")}>
        Split off…
      </Button>
      <Button variant="secondary" size="m" disabled={session === null} onclick={() => open("link")}>Link UPI ID</Button>
      <Button variant="secondary" size="m" disabled={session === null} onclick={() => open("category")}>Goes to…</Button>
    </section>

    <section class="panel row-switch">
      <div>
        <p class="title">Auto-file familiar spends</p>
        <p class="sub">Spends from this merchant file themselves, tagged as auto-filed.</p>
      </div>
      <Switch
        label="Auto-file familiar spends"
        checked={current?.isAutoApproveAllowed ?? false}
        disabled={session === null || autoFileBusy || current === null}
        onchange={toggleAutoFile}
      />
    </section>
  {/if}

  <section class="panel" aria-labelledby="ids-title">
    <div class="head">
      <h2 id="ids-title" class="label">UPI IDs and names</h2>
      {#if editable && payee.identifiers.length > 0}
        <Button variant="ghost" size="m" disabled={session === null} onclick={() => open("forget")}>Forget all</Button>
      {/if}
    </div>
    {#if payee.identifiers.length === 0}
      <p class="sub pad">Nothing stored. New alerts from this merchant will learn it again.</p>
    {:else}
      <ul class="rows">
        {#each payee.identifiers as identifier (identifier.id)}
          <li>
            <span class="copy">
              <span class="sub">{merchantLabelOf(identifier.idType)}</span>
              <strong>{identifier.normalizedValue}</strong>
              <span class="sub">{identifier.source} · last seen {formatDateOnly(identifier.lastSeenAtEpochMs)}</span>
            </span>
            {#if editable}
              <Button variant="ghost" size="m" disabled={session === null} onclick={() => forgetOne(identifier)}>
                Remove
              </Button>
            {/if}
          </li>
        {/each}
      </ul>
    {/if}
  </section>

  <section class="panel" aria-labelledby="spends-title">
    <h2 id="spends-title" class="label pad">Spends from this merchant</h2>
    {#if spends.length === 0}
      <p class="sub pad">No approved spends from this merchant yet.</p>
    {:else}
      <ul class="rows">
        {#each spends as row (row.id)}
          <li>
            <SpendRow
              merchant={row.merchantName ?? payee.displayName}
              sub={ledger.accountName(row.accountId) ?? "Cash"}
              categoryId={row.categoryId}
              amountMinor={row.amountMinor}
              onopen={() => navigate({ name: "ledger" })}
            />
          </li>
        {/each}
      </ul>
    {/if}
  </section>

  <Dialog open={dialog === "rename"} title="Rename merchant" onclose={closeDialog}>
    <form id="rename-form" class="form" onsubmit={submitRename} novalidate>
      <Field id="rename-name" label="Name" bind:value={text} error={message ?? undefined} disabled={busy} />
    </form>
    {#snippet actions()}
      <Button variant="secondary" size="m" onclick={closeDialog}>Cancel</Button>
      <Button variant="primary" size="m" type="submit" loading={busy} form="rename-form">Save name</Button>
    {/snippet}
  </Dialog>

  <Dialog open={dialog === "join"} title="Join into another merchant" onclose={closeDialog}>
    <form id="join-form" class="form" onsubmit={submitJoin} novalidate>
      <p class="sub">{payee?.displayName} and its UPI IDs, spends and rules move into the one you pick. You can undo it.</p>
      <Select id="join-target" label="Join into" value={choice} options={joinOptions} onchange={(next: string) => (choice = next)} />
      {#if message}<p class="error" role="alert">{message}</p>{/if}
    </form>
    {#snippet actions()}
      <Button variant="secondary" size="m" onclick={closeDialog}>Cancel</Button>
      <Button variant="primary" size="m" type="submit" loading={busy} form="join-form">Join</Button>
    {/snippet}
  </Dialog>

  <Dialog open={dialog === "split"} title="Split off UPI IDs" onclose={closeDialog}>
    <form id="split-form" class="form" onsubmit={submitSplit} novalidate>
      <p class="sub">Pick what moves to a new merchant. The rest stays here.</p>
      <ul class="check-list" aria-label="UPI IDs and names to move">
        {#each payee?.identifiers ?? [] as identifier (identifier.id)}
          <li>
            <label class="check">
              <input
                type="checkbox"
                checked={picked.includes(identifier.id)}
                disabled={busy}
                onchange={(event: Event) => togglePicked(identifier, (event.currentTarget as HTMLInputElement).checked)}
              />
              <span>{identifier.normalizedValue}</span>
              <span class="sub">{merchantLabelOf(identifier.idType)}</span>
            </label>
          </li>
        {/each}
      </ul>
      <Field id="split-name" label="New merchant name" bind:value={text} disabled={busy} />
      {#if message}<p class="error" role="alert">{message}</p>{/if}
    </form>
    {#snippet actions()}
      <Button variant="secondary" size="m" onclick={closeDialog}>Cancel</Button>
      <Button variant="primary" size="m" type="submit" loading={busy} form="split-form">Split off</Button>
    {/snippet}
  </Dialog>

  <Dialog open={dialog === "link"} title="Link a UPI ID" onclose={closeDialog}>
    <form id="link-form" class="form" onsubmit={submitLink} novalidate>
      <Field id="link-vpa" label="UPI ID" placeholder="zomato@icici" bind:value={text} error={message ?? undefined} disabled={busy} />
      <label class="check">
        <input type="checkbox" bind:checked={applyToPast} disabled={busy} />
        Also apply to past spends from this UPI ID
      </label>
      <Button variant="ghost" size="m" disabled={busy} onclick={() => void checkPast()}>Check past spends</Button>
      {#if pastHint}<p class="sub">{pastHint}</p>{/if}
    </form>
    {#snippet actions()}
      <Button variant="secondary" size="m" onclick={closeDialog}>Cancel</Button>
      <Button variant="primary" size="m" type="submit" loading={busy} form="link-form">Link UPI ID</Button>
    {/snippet}
  </Dialog>

  <Dialog open={dialog === "category"} title="Goes to" onclose={closeDialog}>
    <form id="category-form" class="form" onsubmit={submitCategory} novalidate>
      <p class="sub">New spends from this merchant file under this category. An existing rule for this merchant is kept.</p>
      <Select id="payee-category" label="Category" value={choice} options={categoryOptions} onchange={(next: string) => (choice = next)} />
      {#if message}<p class="error" role="alert">{message}</p>{/if}
    </form>
    {#snippet actions()}
      <Button variant="secondary" size="m" onclick={closeDialog}>Cancel</Button>
      <Button variant="primary" size="m" type="submit" loading={busy} form="category-form">Save</Button>
    {/snippet}
  </Dialog>

  <Dialog open={dialog === "forget"} title="Forget all UPI IDs?" onclose={closeDialog}>
    <p class="sub">Alerts from these IDs will stop matching this merchant until they are seen again. You can undo this.</p>
    {#snippet actions()}
      <Button variant="secondary" size="m" onclick={closeDialog}>Cancel</Button>
      <Button variant="danger" size="m" loading={busy} onclick={submitForget}>Forget all</Button>
    {/snippet}
  </Dialog>
{/if}

<style>
  .notice,
  .sub,
  .error {
    margin: 0;
    font: var(--v3-type-body-s);
  }

  .notice,
  .sub {
    color: var(--v3-text-2);
  }

  .error {
    color: var(--v3-state-over);
  }

  .panel {
    margin-top: var(--space-24);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-xl);
    background: var(--v3-surface-1);
    color: var(--v3-text-1);
  }

  .actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-8);
    padding: var(--space-16);
  }

  .row-switch {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-16);
    padding: var(--space-16);
  }

  .title {
    margin: 0;
    font: var(--v3-type-label-m);
  }

  .head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: var(--space-8) var(--space-16) 0;
  }

  .label {
    margin: var(--space-8) 0;
    color: var(--v3-text-2);
    font: var(--v3-type-label-m);
  }

  .pad {
    padding: 0 var(--space-16) var(--space-8);
  }

  .rows,
  .check-list {
    margin: 0;
    padding: 0 var(--space-8);
    list-style: none;
  }

  li {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-16);
    min-height: var(--space-48);
    border-bottom: 1px solid var(--v3-line-soft);
  }

  li:last-child {
    border-bottom: 0;
  }

  .copy {
    display: grid;
    min-width: 0;
    overflow-wrap: anywhere;
  }

  .form {
    display: grid;
    gap: var(--space-16);
  }

  .check {
    display: flex;
    align-items: center;
    gap: var(--space-8);
    font: var(--v3-type-body-m);
  }

  .back {
    color: var(--v3-text-1);
    font: var(--v3-type-label-m);
  }

  .back-link {
    display: inline-block;
    margin-bottom: var(--space-8);
    color: var(--v3-text-2);
    font: var(--v3-type-label-m);
    text-decoration: none;
  }
</style>
