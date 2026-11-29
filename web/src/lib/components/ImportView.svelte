<script lang="ts">
  import { importStatement, SyncApiError } from "../api/syncClient";
  import type {
    StatementImportRequest,
    StatementImportResponse,
    SyncAccount,
  } from "../api/types";
  import { defaultAccountDisplayName } from "../accounts/accountSetup";
  import { formatInrFromMinor, formatInrMajor } from "../format/money";
  import { navigate } from "../router";
  import {
    accountLastDigits,
    parseStatementText,
    rewardsToSave,
    supportedStatementLabels,
  } from "../statements/registry";
  import type { ParsedBankStatement } from "../statements/types";
  import {
    extractPdfTextWithPasswordFallback,
    passwordFromFilename,
  } from "../statements/pdf_text";
  import { ledger } from "../store/ledger.svelte";
  import PageHeader from "./PageHeader.svelte";

  let password = $state("");
  let fileName = $state<string | null>(null);
  let parseResult = $state<ParsedBankStatement | null>(null);
  let selectedAccountId = $state("");
  let isParsing = $state(false);
  let isImporting = $state(false);
  let localError = $state<string | null>(null);
  let localInfo = $state<string | null>(null);
  let importResult = $state<StatementImportResponse | null>(null);

  const supportedLabel: string = supportedStatementLabels().join(", ");

  const matchedAccounts = $derived.by((): SyncAccount[] => {
    const parsed: ParsedBankStatement | null = parseResult;
    if (parsed === null) {
      return [];
    }
    const accountNumber: string = parsed.accountNumber;
    const last4: string = accountLastDigits(accountNumber, 4);
    const bankCode: string = parsed.bankCode.toUpperCase();
    return ledger.activeAccounts.filter((account) => {
      if ((account.bankCode ?? "").toUpperCase() !== bankCode || account.lastDigits === null) {
        return false;
      }
      return account.lastDigits === last4 || accountNumber.endsWith(account.lastDigits);
    });
  });

  /** Kind of the account this import lands in: the chosen one, or the one Import would create. */
  const previewAccountKind: string | null = $derived(
    selectedAccountId.length > 0
      ? (ledger.accounts.get(selectedAccountId)?.kind ?? null)
      : parseResult?.transactions.some((txn) => txn.instrumentType === "CREDIT_CARD")
        ? "CREDIT_CARD"
        : "BANK"
  );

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
    importResult = null;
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
      parseResult = parseStatementText(text);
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
    const lastDigits: string = accountLastDigits(parseResult.accountNumber, 4);
    const kind: string =
      parseResult.transactions.some((txn) => txn.instrumentType === "CREDIT_CARD")
        ? "CREDIT_CARD"
        : "BANK";
    const createdId: string | null = await ledger.createAccount({
      displayName: defaultAccountDisplayName(parseResult.bankCode, kind, lastDigits),
      kind,
      bankCode: parseResult.bankCode,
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
      const lastDigits: string = accountLastDigits(parseResult.accountNumber, 4);
      const body: StatementImportRequest = {
        sourceBankCode: parseResult.bankCode,
        accountId,
        statementFromEpochMs: parseResult.statementFromEpochMs,
        statementToEpochMs: parseResult.statementToEpochMs,
        transactions: parseResult.transactions.map((txn) => ({
          occurredAtEpochMs: txn.occurredAtEpochMs,
          type: txn.type,
          amountMinor: txn.amountMinor,
          currencyCode: "INR",
          channel: txn.channel,
          instrumentType: txn.instrumentType,
          instrumentLastDigits: lastDigits,
          merchantName: txn.merchantName,
          reference: txn.reference,
          availableBalanceMinor: txn.availableBalanceMinor,
          descriptionRaw: txn.descriptionRaw,
        })),
        rewards: rewardsToSave(parseResult, ledger.accounts.get(accountId)?.kind ?? null),
      };
      const result = await importStatement(session, body);
      await ledger.refresh();
      importResult = result;
      ledger.showToast({
        message: `Matched ${result.matched} · imported ${result.inserted} misses · already imported ${result.skippedDuplicate}`,
      });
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
    description={`Upload a supported bank PDF (${supportedLabel}). Parsing stays in the browser; only structured rows sync to the phone.`}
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

  {#if importResult}
    <div class="panel result-panel" role="status">
      <h2 class="section-title">Reconciliation result</h2>
      <dl class="facts">
        <div>
          <dt>Matched</dt>
          <dd>{importResult.matched}</dd>
        </div>
        <div>
          <dt>Imported (not in notifications)</dt>
          <dd>{importResult.inserted}</dd>
        </div>
        <div>
          <dt>Already imported</dt>
          <dd>{importResult.skippedDuplicate}</dd>
        </div>
      </dl>
      <p class="meta">
        Matched rows were already captured from notifications. Imported rows had no notification match
        and are tagged <code>statement_only</code>.
      </p>
      {#if importResult.missed.length > 0}
        <div class="table-panel" role="region" aria-label="Statement lines not in notifications">
          <table>
            <thead>
              <tr>
                <th scope="col">Description</th>
                <th scope="col">Type</th>
                <th scope="col">Amount</th>
              </tr>
            </thead>
            <tbody>
              {#each importResult.missed as miss}
                <tr>
                  <td>{miss.descriptionRaw}</td>
                  <td>{miss.type}</td>
                  <td>{formatInrFromMinor(miss.amountMinor, miss.type)}</td>
                </tr>
              {/each}
            </tbody>
          </table>
        </div>
      {/if}
      <div class="actions">
        <button type="button" class="btn btn-primary" onclick={() => navigate({ name: "ledger" })}>
          Open ledger
        </button>
      </div>
    </div>
  {/if}

  {#if parseResult}
    <div class="panel summary">
      <h2 class="section-title">Parsed statement</h2>
      <dl class="facts">
        <div>
          <dt>Format</dt>
          <dd>{parseResult.productLabel}</dd>
        </div>
        <div>
          <dt>Account</dt>
          <dd>{parseResult.accountNumber}</dd>
        </div>
        <div>
          <dt>Period</dt>
          <dd>{parseResult.periodLabel}</dd>
        </div>
        <div>
          <dt>Transactions</dt>
          <dd>{parseResult.transactions.length}</dd>
        </div>
        <div>
          <dt>Balance chain</dt>
          <dd>{parseResult.balanceChainOk ? "OK" : "Warning"}</dd>
        </div>
      </dl>
      {#if parseResult.rewards}
        {@const rewards = parseResult.rewards}
        <h3 class="section-title rewards-title">Rewards and charges on this statement</h3>
        <p class="section-hint">
          {#if rewardsToSave(parseResult, previewAccountKind) !== null}
            Read from the statement. Importing saves these figures on the phone with the transactions, and points
            earned become one Earned entry on the card (once, even if you import this statement again).
          {:else if previewAccountKind !== "CREDIT_CARD"}
            Read from the statement for this preview only. They are saved only when you import into a credit card.
          {:else}
            Read from the statement for this preview only. They are not saved because the statement period was not
            found.
          {/if}
          "Not shown" means Ftracker did not find that figure on this statement.
        </p>
        <dl class="facts">
          <div>
            <dt>Cashback credited</dt>
            <dd class="tabular">{rewards.cashbackMinor === null ? "Not shown" : formatInrMajor(rewards.cashbackMinor)}</dd>
          </div>
          <div>
            <dt>{rewards.pointsLabel === null ? "Points earned" : `${rewards.pointsLabel} earned`}</dt>
            <dd class="tabular">{rewards.pointsEarned === null ? "Not shown" : rewards.pointsEarned.toLocaleString("en-IN")}</dd>
          </div>
          <div>
            <dt>Interest</dt>
            <dd class="tabular">{rewards.interestMinor === null ? "Not shown" : formatInrMajor(rewards.interestMinor)}</dd>
          </div>
          <div>
            <dt>Fees and surcharges</dt>
            <dd class="tabular">{rewards.feesMinor === null ? "Not shown" : formatInrMajor(rewards.feesMinor)}</dd>
          </div>
          <div>
            <dt>GST</dt>
            <dd class="tabular">{rewards.gstMinor === null ? "Not shown" : formatInrMajor(rewards.gstMinor)}</dd>
          </div>
        </dl>
      {/if}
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
          <option value=""
            >Create {parseResult.bankCode} ••••{accountLastDigits(parseResult.accountNumber, 4)}</option
          >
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
              <td>{txn.displayDate}</td>
              <td>{txn.merchantName ?? "—"}</td>
              <td>{txn.type}</td>
              <td>{formatInrFromMinor(txn.amountMinor, txn.type)}</td>
              <td
                >{txn.availableBalanceMinor === null
                  ? "—"
                  : formatInrMajor(txn.availableBalanceMinor)}</td
              >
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
  .summary,
  .result-panel,
  .table-panel {
    display: grid;
    gap: calc(var(--space) * 1.25);
  }

  .actions {
    display: flex;
    flex-wrap: wrap;
    gap: calc(var(--space) * 0.5);
  }

  .meta {
    margin: 0;
    color: var(--c-text-secondary);
    font-size: 0.9rem;
  }

  .banner {
    margin: 0;
    padding: calc(var(--space) * 1.5);
    border-radius: var(--radius-xs);
    background: color-mix(in srgb, var(--c-status-overdue) 12%, var(--c-surface-raised));
    color: var(--c-status-overdue);
  }

  .banner.info {
    background: color-mix(in srgb, var(--c-status-warning) 14%, var(--c-surface-raised));
    color: var(--c-status-warning);
  }

  .rewards-title {
    margin-top: calc(var(--space) * 2);
  }
  .facts {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(min(100%, 10rem), 1fr));
    gap: var(--space);
    margin: 0;
  }

  .facts div {
    display: grid;
    gap: 0.25rem;
  }

  .facts dt {
    margin: 0;
    color: var(--c-text-secondary);
    font-size: 0.8rem;
  }

  .facts dd {
    margin: 0;
    font-weight: 600;
  }

  .warnings {
    margin: 0;
    padding-left: 1.25rem;
    color: var(--c-status-warning);
  }

  .table-panel {
    overflow-x: auto;
  }

  table {
    width: 100%;
    border-collapse: collapse;
  }

  th,
  td {
    padding: 0.5rem 0.6rem;
    text-align: left;
    border-bottom: 1px solid var(--c-border-subtle);
    font-size: 0.9rem;
  }

  th {
    color: var(--c-text-secondary);
    font-weight: 600;
  }
</style>
