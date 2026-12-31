<script lang="ts">
  import { onMount } from "svelte";
  import {
    exportCardStatementsCsv,
    exportLedgerCsv,
    fetchPhoneSettings,
    importLedgerCsv,
    updatePhoneSettings,
    type CsvFile,
    type CsvImportResult,
    type ExportPrivacy,
    type PhoneSettings,
  } from "../api/parity/data";
  import { buildDueTimeline } from "../analytics/dueTimeline";
  import { formatDateOnly, formatInrWhole } from "../format/money";
  import { hrefFor } from "../router";
  import {
    csvDataRowCount,
    importSizeError,
    importTotals,
    upcomingBills,
  } from "../settings/settingsLogic";
  import { describeError, ledger } from "../store/ledger.svelte";
  import Button from "./ds/Button.svelte";
  import Dialog from "./ds/Dialog.svelte";
  import PageHeader from "./ds/PageHeader.svelte";
  import Switch from "./ds/Switch.svelte";

  const BILLS_SHOWN: number = 5;

  let settingsLoaded = $state(false);
  let settingsError = $state<string | null>(null);
  let autoFileFamiliarSpends = $state(false);
  let dueRemindersEnabled = $state(false);

  let exportPrivacy = $state<ExportPrivacy>("masked");
  let includePending = $state(false);
  let includeUnmatched = $state(false);
  let includeStatements = $state(true);
  let exportConfirmOpen = $state(false);
  let isExporting = $state(false);
  let exportError = $state<string | null>(null);

  let importInput = $state<HTMLInputElement | undefined>(undefined);
  let pendingImport = $state<File | null>(null);
  let isImporting = $state(false);
  let importError = $state<string | null>(null);
  let importResult = $state<CsvImportResult | null>(null);

  const bills = $derived(
    upcomingBills(buildDueTimeline(ledger.activeStatements, ledger.activeAccounts), BILLS_SHOWN)
  );
  const totals = $derived(importResult === null ? null : importTotals(importResult));

  onMount(() => {
    const session = ledger.session;
    if (session === null) return;
    fetchPhoneSettings(session)
      .then((phone: PhoneSettings) => {
        autoFileFamiliarSpends = phone.autoFileFamiliarSpends;
        dueRemindersEnabled = phone.dueRemindersEnabled;
        settingsLoaded = true;
      })
      .catch((err: unknown) => {
        settingsError = `Could not read phone settings. ${describeError(err)}`;
      });
  });

  async function changeSetting(key: keyof PhoneSettings, value: boolean): Promise<void> {
    const session = ledger.session;
    if (session === null) return;
    settingsError = null;
    try {
      const saved: PhoneSettings = await updatePhoneSettings(session, { [key]: value });
      autoFileFamiliarSpends = saved.autoFileFamiliarSpends;
      dueRemindersEnabled = saved.dueRemindersEnabled;
    } catch (err: unknown) {
      if (key === "autoFileFamiliarSpends") autoFileFamiliarSpends = !value;
      else dueRemindersEnabled = !value;
      settingsError = `Setting not changed on the phone. ${describeError(err)}`;
    }
  }

  function requestExport(): void {
    if (exportPrivacy === "full") {
      exportConfirmOpen = true;
      return;
    }
    void runExport("masked");
  }

  async function runExport(privacy: ExportPrivacy): Promise<void> {
    const session = ledger.session;
    if (session === null || isExporting) return;
    isExporting = true;
    exportConfirmOpen = false;
    exportError = null;
    try {
      const ledgerFile: CsvFile = await exportLedgerCsv(session, {
        privacy,
        includePending,
        includeUnmatched,
      });
      saveCsvFile(ledgerFile);
      let message: string = `Exported ${csvDataRowCount(ledgerFile.csv)} ledger rows.`;
      if (includeStatements) {
        const bills: CsvFile = await exportCardStatementsCsv(session, privacy);
        saveCsvFile(bills);
        message += ` Saved ${csvDataRowCount(bills.csv)} card bill rows in the second CSV.`;
      }
      ledger.showToast({ message });
    } catch (err: unknown) {
      exportError = `CSV export failed. Your phone data is unchanged. ${describeError(err)}`;
    } finally {
      isExporting = false;
    }
  }

  function saveCsvFile(file: CsvFile): void {
    const url: string = URL.createObjectURL(new Blob([file.csv], { type: "text/csv;charset=utf-8" }));
    const link: HTMLAnchorElement = document.createElement("a");
    link.href = url;
    link.download = file.fileName;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  function onImportFileChange(event: Event): void {
    const input = event.currentTarget as HTMLInputElement;
    const file: File | undefined = input.files?.[0];
    importError = null;
    importResult = null;
    pendingImport = null;
    if (file === undefined) return;
    const sizeError: string | null = importSizeError(file.size);
    if (sizeError !== null) {
      importError = sizeError;
      input.value = "";
      return;
    }
    pendingImport = file;
  }

  function cancelImport(): void {
    pendingImport = null;
    if (importInput !== undefined) importInput.value = "";
  }

  async function runImport(): Promise<void> {
    const session = ledger.session;
    const file: File | null = pendingImport;
    if (session === null || file === null || isImporting) return;
    isImporting = true;
    importError = null;
    try {
      importResult = await importLedgerCsv(session, file);
      cancelImport();
      await ledger.refresh();
    } catch (err: unknown) {
      importError = `CSV import failed. Your phone data is unchanged. ${describeError(err)}`;
    } finally {
      isImporting = false;
    }
  }
</script>

<PageHeader title="Settings" sub="Changes here are saved on your phone." />

<div class="layout">
  <div class="column">
    <section class="panel" aria-labelledby="auto-file-title">
      <div class="switch-row">
        <div class="copy">
          <h2 id="auto-file-title">Auto-file familiar spends</h2>
          <p>
            When you've approved the same payee and category before, new alerts skip Inbox.
            Possible duplicates and transfers are never auto-filed.
          </p>
        </div>
        <Switch
          label="Auto-file familiar spends"
          labelledBy="auto-file-title"
          bind:checked={autoFileFamiliarSpends}
          disabled={!settingsLoaded}
          onchange={(value: boolean) => void changeSetting("autoFileFamiliarSpends", value)}
        />
      </div>
    </section>

    <section class="panel" aria-labelledby="reminders-title">
      <div class="switch-row">
        <div class="copy">
          <h2 id="reminders-title">Remind me about bills</h2>
          <p>
            When on, Ftracker schedules calm local alerts 7 days before, 3 days before, and on the
            due day. Reminders appear as phone notifications; if none show, allow notifications for
            Ftracker on the phone. No data leaves this phone.
          </p>
        </div>
        <Switch
          label="Remind me about bills"
          labelledBy="reminders-title"
          bind:checked={dueRemindersEnabled}
          disabled={!settingsLoaded}
          onchange={(value: boolean) => void changeSetting("dueRemindersEnabled", value)}
        />
      </div>
      <div class="bills">
        <h3>Coming up</h3>
        {#if bills.length === 0}
          <p>No upcoming card bills.</p>
        {:else}
          <ul>
            {#each bills as bill (bill.statement.id)}
              <li>
                {bill.account?.displayName ?? "Card"}, {formatInrWhole(bill.outstandingMinor)} left
                · due {formatDateOnly(bill.statement.dueDateEpochMs)}
              </li>
            {/each}
          </ul>
        {/if}
        <p>Reminders stop once you record the payment.</p>
      </div>
    </section>

    {#if settingsError !== null}
      <p class="error" role="alert">{settingsError}</p>
    {/if}

    <nav class="panel links" aria-label="Spending settings">
      <a class="link-row" href={hrefFor({ name: "organise", tab: "budgets" })}>
        <span class="copy"><strong>Budgets</strong><small>Category caps for this month</small></span>
        <span aria-hidden="true">›</span>
      </a>
      <a class="link-row" href={hrefFor({ name: "organise", tab: "rules" })}>
        <span class="copy"><strong>Rules</strong><small>Merchant text to a category</small></span>
        <span aria-hidden="true">›</span>
      </a>
      <a class="link-row" href={hrefFor({ name: "organise", tab: "merchants" })}>
        <span class="copy">
          <strong>Merchants and people</strong>
          <small>People, merchants, and linked UPI IDs</small>
        </span>
        <span aria-hidden="true">›</span>
      </a>
    </nav>

    <section class="panel" aria-labelledby="phone-only">
      <h2 id="phone-only">Only on your phone</h2>
      <p>Android does not let this browser change these. Do them on the phone:</p>
      <dl class="steps">
        <div>
          <dt>Notification access</dt>
          <dd>Settings › Notification access, then Ftracker. It reads bank and UPI alerts only.</dd>
        </div>
        <div>
          <dt>Battery</dt>
          <dd>Battery, then Unrestricted. Limited can stop capture overnight.</dd>
        </div>
        <div>
          <dt>Sync Mode and PIN</dt>
          <dd>Start sharing on the phone. A new 4-digit PIN each time, and it stops when you say so.</dd>
        </div>
      </dl>
    </section>

    <section class="panel" aria-labelledby="this-browser">
      <h2 id="this-browser">This browser</h2>
      <p>Nothing is kept here except the phone address. The PIN is never saved.</p>
      <div class="actions">
        <Button variant="secondary" size="m" onclick={() => ledger.clearSession()}>Disconnect</Button>
      </div>
    </section>
  </div>

  <div class="column">
    <section class="panel" aria-labelledby="export-title">
      <h2 id="export-title">Export as CSV</h2>
      <p>A plain file. Anyone who has it can read it.</p>
      <fieldset class="options">
        <legend class="sr-only">What to include</legend>
        <label class="option">
          <input type="radio" name="export-privacy" value="masked" bind:group={exportPrivacy} />
          <span class="copy">
            <strong>Hide identifiers</strong>
            <small>UPI IDs, phone numbers, account digits and messages are masked</small>
          </span>
        </label>
        <label class="option">
          <input type="radio" name="export-privacy" value="full" bind:group={exportPrivacy} />
          <span class="copy">
            <strong>Everything as stored</strong>
            <small>Needed to import again later</small>
          </span>
        </label>
        <label class="option">
          <input type="checkbox" bind:checked={includePending} />
          <span class="copy">
            <strong>Spends waiting in Inbox</strong>
            <small>Included as not yet counted</small>
          </span>
        </label>
        <label class="option">
          <input type="checkbox" bind:checked={includeUnmatched} />
          <span class="copy">
            <strong>Alerts we could not read</strong>
            <small>Raw bank text, masked unless you choose Everything as stored</small>
          </span>
        </label>
        <label class="option">
          <input type="checkbox" bind:checked={includeStatements} />
          <span class="copy">
            <strong>Card bills, as a second file</strong>
            <small>Saved as ftracker-card-statements-YYYY-MM-DD.csv</small>
          </span>
        </label>
      </fieldset>
      <div class="actions">
        <Button onclick={requestExport} loading={isExporting} disabled={isExporting}>Export CSV</Button>
        <span class="note">If you change phones, pick “Everything as stored”.</span>
      </div>
      {#if exportError !== null}
        <p class="error" role="alert">{exportError}</p>
      {/if}
    </section>

    <section class="panel" aria-labelledby="import-title">
      <h2 id="import-title">Import a CSV</h2>
      <ul class="checks">
        <li><strong>Adds what is missing.</strong> Rows already here stay as they are.</li>
        <li><strong>Never wipes anything.</strong> If it fails, nothing changes.</li>
        <li>
          <strong>Masked files work too.</strong> A Full export restores identifiers as stored. A
          Masked export restores amounts, merchants, categories and notes; account digits and raw
          text stay masked.
        </li>
      </ul>
      <div class="actions">
        <input
          bind:this={importInput}
          type="file"
          accept=".csv,text/csv"
          aria-label="Ledger CSV file"
          disabled={isImporting}
          onchange={onImportFileChange}
        />
      </div>
      {#if importError !== null}
        <p class="error" role="alert">{importError}</p>
      {/if}
      {#if totals !== null}
        <div class="result" role="status">
          <p><strong>Import finished.</strong></p>
          <dl>
            <div><dt>Added</dt><dd class="tabular">{totals.added}</dd></div>
            <div><dt>Already here, skipped</dt><dd class="tabular">{totals.alreadyHere}</dd></div>
          </dl>
          <p>Approved spends count in their own months.</p>
        </div>
      {/if}
    </section>
  </div>
</div>

<Dialog open={exportConfirmOpen} title="Save a full copy?" onclose={() => (exportConfirmOpen = false)}>
  <p>
    This file will show account digits, UPI IDs and bank messages in full. Keep it somewhere only
    you can open.
  </p>
  {#snippet actions()}
    <Button
      variant="secondary"
      size="m"
      onclick={() => {
        exportPrivacy = "masked";
        exportConfirmOpen = false;
      }}>Hide identifiers instead</Button
    >
    <Button size="m" onclick={() => void runExport("full")}>Save full copy</Button>
  {/snippet}
</Dialog>

<Dialog open={pendingImport !== null} title="Import this CSV?" onclose={cancelImport}>
  <p>
    Ftracker will merge {pendingImport?.name ?? "this file"} into this phone. Rows with an id already
    here stay as they are, and the ledger is never wiped. The file is plain text.
  </p>
  {#snippet actions()}
    <Button variant="secondary" size="m" onclick={cancelImport}>Cancel</Button>
    <Button size="m" loading={isImporting} disabled={isImporting} onclick={() => void runImport()}
      >Import</Button
    >
  {/snippet}
</Dialog>

<style>
  .layout {
    display: grid;
    gap: var(--space-16);
    align-items: start;
  }

  .column {
    display: grid;
    gap: var(--space-16);
    min-width: 0;
  }

  @media (min-width: 900px) {
    .layout {
      grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
    }
  }

  .panel {
    display: grid;
    gap: var(--space-12);
    padding: var(--space-20) var(--space-24);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-xl);
    background: var(--v3-surface-1);
    color: var(--v3-text-1);
  }

  h2 {
    margin: 0;
    font: var(--v3-type-title-m);
    letter-spacing: var(--v3-track-title-m);
  }

  h3 {
    margin: 0;
    font: var(--v3-type-label-l);
    color: var(--v3-text-2);
  }

  p,
  li,
  dd {
    margin: 0;
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }

  ul {
    display: grid;
    gap: var(--space-8);
    margin: 0;
    padding-left: var(--space-20);
  }

  .switch-row {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: var(--space-16);
  }

  .copy {
    display: grid;
    gap: var(--space-4);
    min-width: 0;
  }

  .copy strong {
    color: var(--v3-text-1);
    font: var(--v3-type-label-l);
  }

  .copy small {
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
  }

  .bills {
    display: grid;
    gap: var(--space-8);
    padding-top: var(--space-12);
    border-top: 1px solid var(--v3-line-soft);
  }

  .bills ul {
    padding-left: 0;
    list-style: none;
  }

  .links {
    gap: 0;
    padding: 0;
  }

  .link-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-12);
    min-height: var(--size-touch-min);
    padding: var(--space-16) var(--space-24);
    border-top: 1px solid var(--v3-line-soft);
    color: var(--v3-text-1);
    text-decoration: none;
  }

  .links .link-row:first-child {
    border-top: 0;
  }

  .link-row:hover {
    background: var(--v3-surface-2);
  }

  .link-row:focus-visible {
    outline: 2px solid var(--c-accent-default);
    outline-offset: -2px;
  }

  .steps {
    display: grid;
    gap: var(--space-12);
    margin: 0;
  }

  .steps dt {
    color: var(--v3-text-1);
    font: var(--v3-type-label-l);
  }

  .steps dd {
    font: var(--v3-type-body-s);
  }

  .options {
    display: grid;
    gap: var(--space-12);
    margin: 0;
    padding: 0;
    border: 0;
  }

  .option {
    display: flex;
    align-items: flex-start;
    gap: var(--space-12);
    min-height: var(--size-touch-min);
    cursor: pointer;
  }

  .option input {
    width: 20px;
    height: 20px;
    margin-top: var(--space-4);
    accent-color: var(--c-accent-default);
  }

  .actions {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-12);
  }

  .note {
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
  }

  .checks {
    list-style: none;
    padding-left: 0;
  }

  .checks li {
    position: relative;
    padding-left: var(--space-24);
  }

  .checks li::before {
    content: "✓";
    position: absolute;
    left: 0;
    color: var(--v3-state-positive);
  }

  .result {
    display: grid;
    gap: var(--space-8);
    padding: var(--space-12) var(--space-16);
    border-radius: var(--radius-md);
    background: var(--v3-surface-2);
  }

  .result dl {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-24);
    margin: 0;
  }

  .result dt {
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
  }

  .result dd {
    color: var(--v3-text-1);
    font: var(--v3-type-amount-m);
  }

  .error {
    color: var(--v3-state-over);
    font: var(--v3-type-body-m);
  }
</style>
