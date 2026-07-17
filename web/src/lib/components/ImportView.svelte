<script lang="ts">
  import { importStatement, SyncApiError } from "../api/syncClient";
  import type { StatementImportRequest, SyncAccount } from "../api/types";
  import { defaultAccountDisplayName } from "../accounts/accountSetup";
  import { formatInrFromMinor, formatInrMajor } from "../format/money";
  import { navigate } from "../router";
  import {
    accountLastDigits,
    parseSbiSavingsStatementText,
    sbiDateToEpochMs,
    sbiPeriodDateToEpochMs,
    type SbiParseResult,
  } from "../statements/sbi_savings_parser";
  import {
    extractPdfTextWithPasswordFallback,
    passwordFromFilename,
  } from "../statements/pdf_text";
  import { ledger } from "../store/ledger.svelte";
  import PageHeader from "./PageHeader.svelte";

  let password = $state("");
  let fileName = $state<string | null>(null);
  let parseResult = $state<SbiParseResult | null>(null);
  let selectedAccountId = $state("");
  let isParsing = $state(false);
  let isImporting = $state(false);
  let localError = $state<string | null>(null);
  let localInfo = $state<string | null>(null);

  const matchedAccounts = $derived.by((): SyncAccount[] => {
    const parsed: SbiParseResult | null = parseResult;
    if (parsed === null) {
      return [];
    }
    const accountNumber: string = parsed.header.accountNumber;
    const last4: string = accountLastDigits(accountNumber, 4);
    return ledger.activeAccounts.filter((account) => {
      if ((account.bankCode ?? "").toUpperCase() !== "SBI" || account.lastDigits === null) {
        return false;
      }
      return account.lastDigits === last4 || accountNumber.endsWith(account.lastDigits);
    });
  });

  $effect(() => {
    if (parseResult === null) {
      return;
    }
    if (selectedAccountId.length > 0) {
      return;
    }
    if (matchedAccounts.length === 1) {
      selectedAccountId = matchedAccounts[0].id;
    }
  });

  async function onFileChange(event: Event): Promise<void> {
    const input = event.currentTarget as HTMLInputElement;
    const file: File | undefined = input.files?.[0];
    localError = null;
    localInfo = null;
    parseResult = null;
    selectedAccountId = "";
    if (file === undefined) {
      fileName = null;
      return;
    }
    fileName = file.name;
    password = passwordFromFilename(file.name);
    await parseFile(file);
  }

  async function parseFile(file: File): Promise<void> {
    isParsing = true;
    localError = null;
    localInfo = null;
    try {
      const data: ArrayBuffer = await file.arrayBuffer();
      const text: string = await extractPdfTextWithPasswordFallback(
        data,
        password.trim() || undefined
      );
      parseResult = parseSbiSavingsStatementText(text);
      if (!parseResult.balanceChainOk) {
        localInfo = "Parsed with balance-chain warning — review rows before importing.";
      }
    } catch (err: unknown) {
      parseResult = null;
      localError = err instanceof Error ? err.message : "Failed to parse PDF";
    } finally {
      isParsing = false;
    }
  }

  async function onReparse(): Promise<void> {
    const input = document.getElementById("statement-file") as HTMLInputElement | null;
    const file: File | undefined = input?.files?.[0];
    if (file === undefined) {
      localError = "Choose a PDF first";
      return;
    }
    await parseFile(file);
  }

  async function ensureAccountId(): Promise<string | null> {
    if (selectedAccountId.length > 0) {
      return selectedAccountId;
    }
    if (parseResult === null) {
      return null;
    }
    const lastDigits: string = accountLastDigits(parseResult.header.accountNumber, 4);
    const createdId: string | null = await ledger.createAccount({
      displayName: defaultAccountDisplayName("SBI", "BANK", lastDigits),
      kind: "BANK",
      bankCode: "SBI",
      lastDigits,
      creditLimitMinor: null,
      rewardBaseBps: null,
    });
    if (createdId !== null) {
      selectedAccountId = createdId;
    }
    return createdId;
  }

  async function onImport(): Promise<void> {
    const session = ledger.session;
    if (session === null || parseResult === null || isImporting) {
      return;
    }
    isImporting = true;
    localError = null;
    localInfo = null;
    try {
      const accountId: string | null = await ensureAccountId();
      if (accountId === null) {
        localError = "Could not resolve an account for this statement";
        return;
      }
      const lastDigits: string = accountLastDigits(parseResult.header.accountNumber, 4);
      const body: StatementImportRequest = {
        sourceBankCode: "SBI",
        accountId,
        statementFromEpochMs: sbiPeriodDateToEpochMs(parseResult.header.statementFrom),
        statementToEpochMs: sbiPeriodDateToEpochMs(parseResult.header.statementTo),
        transactions: parseResult.transactions.map((txn) => ({
          occurredAtEpochMs: sbiDateToEpochMs(txn.txnDate),
          type: txn.type,
          amountMinor: txn.amountMinor,
          currencyCode: "INR",
          channel: txn.channel === "OTHER" ? "UNKNOWN" : txn.channel,
          instrumentType: "ACCOUNT",
          instrumentLastDigits: lastDigits,
          merchantName: txn.merchantName,
          reference: txn.reference,
          availableBalanceMinor: txn.balanceMinor,
          descriptionRaw: txn.descriptionRaw,
        })),
      };
      const result = await importStatement(session, body);
      await ledger.refresh();
      ledger.showToast({
        message: `Imported ${result.inserted} · skipped ${result.skippedDuplicate} duplicates`,
      });
      navigate({ name: "ledger" });
    } catch (err: unknown) {
      if (err instanceof SyncApiError) {
        localError = err.message;
      } else {
        localError = err instanceof Error ? err.message : "Import failed";
      }
    } finally {
      isImporting = false;
    }
  }
</script>

<section class="import">
  <PageHeader
    title="Import statement"
    description="Upload an SBI savings account PDF. Parsing stays in the browser; only structured rows sync to the phone."
  />

  <div class="panel form-panel">
    <label class="field">
      <span>Statement PDF</span>
      <input
        id="statement-file"
        type="file"
        accept="application/pdf,.pdf"
        onchange={(event) => void onFileChange(event)}
      />
    </label>
    <label class="field">
      <span>PDF password</span>
      <input
        type="password"
        autocomplete="off"
        bind:value={password}
        placeholder="Defaults to filename without .pdf"
      />
    </label>
    <div class="actions">
      <button
        type="button"
        class="btn btn-ghost"
        disabled={isParsing || fileName === null}
        onclick={() => void onReparse()}
      >
        {isParsing ? "Parsing…" : "Parse again"}
      </button>
    </div>
    {#if fileName}
      <p class="meta">File: {fileName}</p>
    {/if}
  </div>

  {#if localError}
    <p class="banner" role="alert">{localError}</p>
  {/if}
  {#if localInfo}
    <p class="banner info" role="status">{localInfo}</p>
  {/if}

  {#if parseResult}
    <div class="panel summary">
      <h2 class="section-title">Parsed statement</h2>
      <dl class="facts">
        <div>
          <dt>Account</dt>
          <dd>{parseResult.header.accountNumber}</dd>
        </div>
        <div>
          <dt>Period</dt>
          <dd>{parseResult.header.statementFrom} → {parseResult.header.statementTo}</dd>
        </div>
        <div>
          <dt>Transactions</dt>
          <dd>{parseResult.transactions.length}</dd>
        </div>
        <div>
          <dt>Balance chain</dt>
          <dd>{parseResult.balanceChainOk ? "OK" : "Warning"}</dd>
        </div>
        {#if parseResult.header.clearBalanceMinor !== null}
          <div>
            <dt>Clear balance</dt>
            <dd>{formatInrMajor(parseResult.header.clearBalanceMinor)}</dd>
          </div>
        {/if}
      </dl>
      {#if parseResult.warnings.length > 0}
        <ul class="warnings">
          {#each parseResult.warnings as warning}
            <li>{warning}</li>
          {/each}
        </ul>
      {/if}

      <label class="field">
        <span>Import into account</span>
        <select bind:value={selectedAccountId}>
          <option value="">Create SBI ••••{accountLastDigits(parseResult.header.accountNumber, 4)}</option>
          {#each matchedAccounts as account}
            <option value={account.id}>{account.displayName}</option>
          {/each}
          {#each ledger.activeAccounts.filter((account) => !matchedAccounts.some((m) => m.id === account.id)) as account}
            <option value={account.id}>{account.displayName}</option>
          {/each}
        </select>
      </label>

      <button
        type="button"
        class="btn btn-primary"
        disabled={isImporting}
        onclick={() => void onImport()}
      >
        {isImporting ? "Importing…" : `Import ${parseResult.transactions.length} transactions`}
      </button>
    </div>

    <div class="panel table-panel" role="region" aria-label="Parsed transactions">
      <table>
        <thead>
          <tr>
            <th scope="col">Date</th>
            <th scope="col">Merchant</th>
            <th scope="col">Type</th>
            <th scope="col">Amount</th>
            <th scope="col">Balance</th>
          </tr>
        </thead>
        <tbody>
          {#each parseResult.transactions as txn}
            <tr>
              <td>{txn.txnDate}</td>
              <td>{txn.merchantName ?? txn.txnClass ?? "—"}</td>
              <td>{txn.type}</td>
              <td>{formatInrFromMinor(txn.amountMinor, txn.type)}</td>
              <td>{formatInrMajor(txn.balanceMinor)}</td>
            </tr>
          {/each}
        </tbody>
      </table>
    </div>
  {/if}
</section>

<style>
  .import {
    display: grid;
    gap: calc(var(--space) * 1.5);
  }

  .form-panel,
  .summary {
    display: grid;
    gap: calc(var(--space) * 1.25);
    padding: calc(var(--space) * 1.75);
  }

  .field {
    display: grid;
    gap: calc(var(--space) * 0.5);
  }

  .field span {
    font-size: 0.85rem;
    color: var(--muted);
  }

  .actions {
    display: flex;
    gap: var(--space);
  }

  .meta {
    margin: 0;
    color: var(--muted);
    font-size: 0.9rem;
  }

  .facts {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(10rem, 1fr));
    gap: calc(var(--space) * 1);
    margin: 0;
  }

  .facts div {
    display: grid;
    gap: 0.25rem;
  }

  .facts dt {
    margin: 0;
    color: var(--muted);
    font-size: 0.8rem;
  }

  .facts dd {
    margin: 0;
    font-variant-numeric: tabular-nums;
  }

  .warnings {
    margin: 0;
    padding-left: 1.25rem;
    color: var(--warning, #a65b00);
  }

  .banner.info {
    background: color-mix(in srgb, var(--accent, #2f5d8c) 12%, transparent);
  }

  .table-panel {
    overflow: auto;
    padding: 0;
  }

  table {
    width: 100%;
    border-collapse: collapse;
    font-variant-numeric: tabular-nums;
  }

  th,
  td {
    padding: calc(var(--space) * 0.9) calc(var(--space) * 1.25);
    text-align: left;
    border-bottom: 1px solid var(--border);
  }

  th {
    color: var(--muted);
    font-weight: 500;
    font-size: 0.8rem;
  }
</style>
