<script lang="ts">
  import { labelCategory } from "../categories";
  import { fetchUnlinkedVpas, type UnlinkedVpa } from "../api/parity/payees";
  import type { SyncCounterparty } from "../api/types";
  import { formatDateOnly, formatInrWhole } from "../format/money";
  import { actionMessage, createPayee, linkOwnUpi, linkUpi } from "../organise/actions";
  import { isEditablePayee, ownUpiAccounts, payeeNameError, payeeStats, upiIdError } from "../organise/payeeEdits";
  import { usualCategoryId } from "../organise/ruleEdits";
  import { hrefFor } from "../router";
  import { describeError, ledger } from "../store/ledger.svelte";
  import { organise } from "../store/organise.svelte";
  import Button from "./ds/Button.svelte";
  import Dialog from "./ds/Dialog.svelte";
  import EmptyState from "./ds/EmptyState.svelte";
  import Field from "./ds/Field.svelte";
  import PageHeader from "./ds/PageHeader.svelte";
  import Select from "./ds/Select.svelte";

  const NEW_MERCHANT: string = "__new__";

  let unlinked: UnlinkedVpa[] = $state([]);
  let unlinkedError: string | null = $state(null);
  let query: string = $state("");
  let linking: UnlinkedVpa | null = $state(null);
  let target: string = $state("");
  let newName: string = $state("");
  let applyToPast: boolean = $state(true);
  let linkMessage: string | null = $state(null);
  let saving: boolean = $state(false);

  const session = $derived(ledger.session);
  const live: SyncCounterparty[] = $derived(ledger.counterparties.filter((row) => row.deletedAtEpochMs === null));

  const linkOptions = $derived([
    { value: "", label: "Choose a merchant" },
    ...live
      .filter(isEditablePayee)
      .sort((a, b) => a.displayName.localeCompare(b.displayName))
      .map((row) => ({ value: row.id, label: row.displayName })),
    { value: NEW_MERCHANT, label: "New merchant…" },
    ...ownUpiAccounts(ledger.activeAccounts).map((row) => ({ value: `own:${row.id}`, label: `This is me: ${row.displayName}` })),
  ]);

  const rows = $derived.by(() => {
    const needle: string = query.trim().toLowerCase();
    const now: Date = new Date();
    return live
      .filter((row) => {
        if (needle === "") return true;
        return (
          row.displayName.toLowerCase().includes(needle) ||
          row.identifiers.some((id) => id.normalizedValue.toLowerCase().includes(needle))
        );
      })
      .map((row) => ({
        payee: row,
        stats: payeeStats(ledger.activeRows, row.id, now),
        usual: usualCategoryId(row, organise.rules),
      }))
      .sort((a, b) => b.stats.totalMinor - a.stats.totalMinor || a.payee.displayName.localeCompare(b.payee.displayName));
  });

  $effect(() => {
    const current: typeof session = ledger.session;
    void ledger.lastSyncedAtEpochMs;
    if (current === null) {
      unlinked = [];
      return;
    }
    let cancelled: boolean = false;
    fetchUnlinkedVpas(current)
      .then((result) => {
        if (!cancelled) {
          unlinked = result.items;
          unlinkedError = null;
        }
      })
      .catch((error: unknown) => {
        if (!cancelled) unlinkedError = describeError(error);
      });
    return () => {
      cancelled = true;
    };
  });

  function openLink(row: UnlinkedVpa): void {
    linking = row;
    target = "";
    newName = row.merchantName ?? "";
    applyToPast = true;
    linkMessage = null;
  }

  async function saveLink(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    if (linking === null || session === null || saving) return;
    const vpa: string = linking.vpa;
    const vpaProblem: string | null = upiIdError(vpa);
    if (vpaProblem !== null) {
      linkMessage = vpaProblem;
      return;
    }
    if (target === "") {
      linkMessage = "Choose a merchant, or pick New merchant.";
      return;
    }
    saving = true;
    linkMessage = null;
    try {
      if (target.startsWith("own:")) {
        await linkOwnUpi(target.slice(4), vpa, applyToPast);
        linking = null;
        unlinked = unlinked.filter((row) => row.vpa !== vpa);
        ledger.showToast({ message: `Linked ${vpa} to your account.` });
        return;
      }
      let payeeId: string = target;
      if (target === NEW_MERCHANT) {
        const nameProblem: string | null = payeeNameError(newName);
        if (nameProblem !== null) {
          linkMessage = nameProblem;
          return;
        }
        payeeId = await createPayee(newName, "MERCHANT");
      }
      const payee: SyncCounterparty | undefined = ledger.counterparties.find((row) => row.id === payeeId);
      const linked: number = await linkUpi(
        { id: payeeId, updatedAtEpochMs: payee?.updatedAtEpochMs ?? 0 },
        vpa,
        applyToPast,
      );
      linking = null;
      unlinked = unlinked.filter((row) => row.vpa !== vpa);
      ledger.showToast({ message: `Linked ${vpa}${linked > 0 ? ` to ${linked} spend${linked === 1 ? "" : "s"}` : ""}.` });
    } catch (error) {
      linkMessage = actionMessage(error);
    } finally {
      saving = false;
    }
  }
</script>

<PageHeader
  title="Merchants"
  sub={`${live.length} ${live.length === 1 ? "name" : "names"}, learned when you approve. Open one to join, split or rename it.`}
/>

{#if organise.syncError}
  <p class="notice" role="status">Could not refresh from the phone: {organise.syncError}</p>
{/if}

<div class="search">
  <Field id="merchant-search" label="Search names or UPI IDs" bind:value={query} />
</div>

{#if unlinkedError !== null}
  <p class="notice" role="status">Could not load UPI IDs to match: {unlinkedError}</p>
{:else if unlinked.length > 0}
  <section class="group" aria-labelledby="unlinked-title">
    <h2 id="unlinked-title" class="label">Who is this? UPI IDs not matched yet</h2>
    <ul class="panel">
      {#each unlinked as row (row.vpa)}
        <li>
          <span class="copy">
            <strong>{row.vpa}</strong>
            <span class="sub">
              {row.alertCount} {row.alertCount === 1 ? "alert" : "alerts"}{row.merchantName ? `, seen as ${row.merchantName}` : ""} · last {formatDateOnly(row.lastSeenAtEpochMs)}
            </span>
          </span>
          <Button variant="secondary" size="m" disabled={session === null} onclick={() => openLink(row)}>Link</Button>
        </li>
      {/each}
    </ul>
  </section>
{/if}

{#if live.length === 0}
  <EmptyState title="No merchants yet" body="Merchants are learned when you approve a spend on your phone." />
{:else if rows.length === 0}
  <p class="hint">No merchant matches “{query}”.</p>
{:else}
  <div class="table-wrap">
    <table class="table">
      <thead>
        <tr>
          <th scope="col">Name</th>
          <th scope="col">Usual category</th>
          <th scope="col" class="num">Spends</th>
          <th scope="col" class="num">Last</th>
          <th scope="col" class="num">Total</th>
        </tr>
      </thead>
      <tbody>
        {#each rows as row (row.payee.id)}
          <tr>
            <td>
              <a class="name" href={hrefFor({ name: "merchant", counterpartyId: row.payee.id })}>
                {row.payee.displayName}
              </a>
            </td>
            <td>{row.usual === null ? "None yet" : labelCategory(row.usual, ledger.categories)}</td>
            <td class="num">
              {row.stats.spendCount === 0 ? "No spends" : `${row.stats.spendCount} ${row.stats.spendCount === 1 ? "spend" : "spends"}`}
            </td>
            <td class="num">{row.stats.lastAtEpochMs === null ? "—" : formatDateOnly(row.stats.lastAtEpochMs)}</td>
            <td class="num tabular">{formatInrWhole(row.stats.totalMinor)}</td>
          </tr>
        {/each}
      </tbody>
    </table>
  </div>
{/if}

<Dialog open={linking !== null} title="Link a UPI ID" onclose={() => (linking = null)}>
  <form id="link-upi-form" class="form" onsubmit={saveLink} novalidate>
    <p class="hint"><strong>{linking?.vpa}</strong> will count as this merchant from now on.</p>
    <Select
      id="link-target"
      label="Merchant"
      value={target}
      options={linkOptions}
      onchange={(next: string) => (target = next)}
    />
    {#if target === NEW_MERCHANT}
      <Field id="link-new-name" label="Merchant name" bind:value={newName} disabled={saving} />
    {/if}
    <label class="check">
      <input type="checkbox" bind:checked={applyToPast} disabled={saving} />
      Also apply to past spends from this UPI ID
    </label>
    {#if linkMessage}<p class="error" role="alert">{linkMessage}</p>{/if}
  </form>
  {#snippet actions()}
    <Button variant="secondary" size="m" onclick={() => (linking = null)}>Cancel</Button>
    <Button variant="primary" size="m" type="submit" loading={saving} form="link-upi-form">Link UPI ID</Button>
  {/snippet}
</Dialog>

<style>
  .notice,
  .hint,
  .error {
    margin: 0 0 var(--space-16);
    font: var(--v3-type-body-s);
  }

  .notice,
  .hint {
    color: var(--v3-text-2);
  }

  .error {
    color: var(--v3-state-over);
  }

  .search {
    margin: var(--space-16) 0 var(--space-24);
    max-width: 28rem;
  }

  .group {
    margin-bottom: var(--space-24);
  }

  .label {
    margin: 0 0 var(--space-8);
    color: var(--v3-text-2);
    font: var(--v3-type-label-m);
  }

  .panel {
    margin: 0;
    padding: 0 var(--space-16);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-xl);
    background: var(--v3-surface-1);
    color: var(--v3-text-1);
    list-style: none;
  }

  li {
    display: flex;
    justify-content: space-between;
    align-items: center;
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

  .sub {
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
  }

  .table-wrap {
    overflow-x: auto;
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-xl);
    background: var(--v3-surface-1);
  }

  .table {
    width: 100%;
    border-collapse: collapse;
    color: var(--v3-text-1);
    font: var(--v3-type-body-m);
  }

  th,
  td {
    padding: var(--space-12) var(--space-16);
    border-bottom: 1px solid var(--v3-line-soft);
    text-align: left;
    white-space: nowrap;
  }

  th {
    color: var(--v3-text-2);
    font: var(--v3-type-label-m);
  }

  tr:last-child td {
    border-bottom: 0;
  }

  .num {
    text-align: right;
  }

  .name {
    color: var(--v3-text-1);
    text-decoration: none;
  }

  .name:hover {
    text-decoration: underline;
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
</style>
