<script lang="ts">
  import { importStatement, SyncApiError } from "../api/syncClient";
  import type { StatementImportRequest, StatementImportResponse, SyncAccount } from "../api/types";
  import { defaultAccountDisplayName } from "../accounts/accountSetup";
  import { formatDateOnly, formatInrMajor } from "../format/money";
  import { hrefFor, navigate } from "../router";
  import {
    accountLastDigits,
    parseStatementText,
    rewardsToSave,
    supportedStatementLabels,
  } from "../statements/registry";
  import type { ParsedBankStatement } from "../statements/types";
  import { extractPdfTextWithPasswordFallback, passwordFromFilename } from "../statements/pdf_text";
  import { ledger } from "../store/ledger.svelte";
  import Button from "./ds/Button.svelte";
  import Field from "./ds/Field.svelte";
  import PageHeader from "./ds/PageHeader.svelte";
  import Select from "./ds/Select.svelte";
  import Skeleton from "./ds/Skeleton.svelte";

  type Step =
    | "choose"
    | "reading"
    | "password"
    | "wrong-password"
    | "unsupported"
    | "error"
    | "preview"
    | "importing"
    | "done";

  const NEW_ACCOUNT: string = "new";

  let step = $state<Step>("choose");
  let fileName = $state<string | null>(null);
  let fileData = $state<ArrayBuffer | null>(null);
  let password = $state("");
  let parsed = $state<ParsedBankStatement | null>(null);
  let selectedAccountId = $state(NEW_ACCOUNT);
  let errorText = $state<string | null>(null);
  let result = $state<StatementImportResponse | null>(null);
  let resultAccountId = $state<string | null>(null);

  const supported: string = supportedStatementLabels().join(", ");

  const matchedAccounts: SyncAccount[] = $derived.by(() => {
    const statement: ParsedBankStatement | null = parsed;
    if (statement === null) return [];
    const last4: string = accountLastDigits(statement.accountNumber, 4);
    const bankCode: string = statement.bankCode.toUpperCase();
    return ledger.activeAccounts.filter(
      (account) =>
        (account.bankCode ?? "").toUpperCase() === bankCode &&
        account.lastDigits !== null &&
        (account.lastDigits === last4 || statement.accountNumber.endsWith(account.lastDigits)),
    );
  });

  const statementKind: string = $derived(
    parsed?.transactions.some((txn) => txn.instrumentType === "CREDIT_CARD") ? "CREDIT_CARD" : "BANK",
  );
  const newAccountName: string = $derived(
    parsed === null ? "" : defaultAccountDisplayName(parsed.bankCode, statementKind, accountLastDigits(parsed.accountNumber, 4)),
  );
  const accountOptions = $derived([
    ...matchedAccounts.map((account) => ({ value: account.id, label: `${account.displayName}` })),
    { value: NEW_ACCOUNT, label: `Create ${newAccountName}` },
  ]);
  const chosenKind: string = $derived(
    selectedAccountId === NEW_ACCOUNT ? statementKind : (ledger.accounts.get(selectedAccountId)?.kind ?? statementKind),
  );
  const totals = $derived.by(() => {
    const txns = parsed?.transactions ?? [];
    let out = 0;
    let inward = 0;
    for (const txn of txns) {
      if (txn.type === "CREDIT") inward += txn.amountMinor;
      else out += txn.amountMinor;
    }
    return { out, inward, count: txns.length };
  });
  const rewardsSaved: boolean = $derived(parsed !== null && rewardsToSave(parsed, chosenKind) !== null);

  function isPasswordError(err: unknown): boolean {
    return typeof err === "object" && err !== null && "name" in err && (err as { name: unknown }).name === "PasswordException";
  }

  async function readWith(typed: boolean, pw: string | undefined): Promise<void> {
    if (fileData === null) return;
    step = "reading";
    errorText = null;
    try {
      const text: string = await extractPdfTextWithPasswordFallback(fileData, pw);
      parsed = parseStatementText(text);
      selectedAccountId = matchedAccounts[0]?.id ?? NEW_ACCOUNT;
      step = "preview";
    } catch (err: unknown) {
      if (isPasswordError(err)) {
        step = typed ? "wrong-password" : "password";
        return;
      }
      if (err instanceof Error && err.message.startsWith("No supported statement")) {
        step = "unsupported";
        return;
      }
      errorText = err instanceof Error ? err.message : "Could not read this PDF.";
      step = "error";
    }
  }

  async function onFileChange(event: Event): Promise<void> {
    const file: File | undefined = (event.currentTarget as HTMLInputElement).files?.[0];
    if (file === undefined) return;
    fileName = file.name;
    fileData = await file.arrayBuffer();
    parsed = null;
    result = null;
    password = "";
    await readWith(false, passwordFromFilename(file.name));
  }

  async function onUnlock(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    const typed: string = password.trim();
    if (typed === "") return;
    await readWith(true, typed);
  }

  function reset(): void {
    step = "choose";
    fileName = null;
    fileData = null;
    password = "";
    parsed = null;
    result = null;
    errorText = null;
    selectedAccountId = NEW_ACCOUNT;
  }

  async function doImport(): Promise<void> {
    const session = ledger.session;
    const statement: ParsedBankStatement | null = parsed;
    if (session === null || statement === null) return;
    step = "importing";
    errorText = null;
    try {
      let accountId: string | null = selectedAccountId === NEW_ACCOUNT ? null : selectedAccountId;
      if (accountId === null) {
        accountId = await ledger.createAccount({
          displayName: newAccountName,
          kind: statementKind,
          bankCode: statement.bankCode,
          lastDigits: accountLastDigits(statement.accountNumber, 4),
          creditLimitMinor: null,
          rewardBaseBps: null,
        });
        if (accountId === null) throw new Error("Could not create the account for this statement.");
      }
      const lastDigits: string = accountLastDigits(statement.accountNumber, 4);
      const body: StatementImportRequest = {
        sourceBankCode: statement.bankCode,
        accountId,
        statementFromEpochMs: statement.statementFromEpochMs,
        statementToEpochMs: statement.statementToEpochMs,
        transactions: statement.transactions.map((txn) => ({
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
        rewards: rewardsToSave(statement, ledger.accounts.get(accountId)?.kind ?? null),
      };
      const response: StatementImportResponse = await importStatement(session, body);
      await ledger.refresh();
      result = response;
      resultAccountId = accountId;
      step = "done";
    } catch (err: unknown) {
      errorText = err instanceof SyncApiError || err instanceof Error ? err.message : "Import failed. Nothing was changed.";
      step = "preview";
    }
  }
</script>

<div class="page">
  <a class="back" href={hrefFor({ name: "cards" })}>← Accounts</a>
  <PageHeader
    title="Import statement"
    sub="Read in this browser. Only the rows go to your phone, and the PDF stays here."
  />

  {#if step === "choose"}
    <section class="panel" aria-labelledby="choose-title">
      <h2 id="choose-title" class="title">Choose a statement</h2>
      <p class="helper">Supported: {supported}. The password is the file name without .pdf, unless your bank uses another.</p>
      <label class="pick">
        <span class="sr-only">Statement PDF</span>
        <input id="statement-file" type="file" accept="application/pdf,.pdf" onchange={(event) => void onFileChange(event)} />
      </label>
    </section>
  {:else if step === "reading"}
    <section class="panel" aria-busy="true" aria-live="polite">
      <h2 class="title">Reading {fileName ?? "statement"}…</h2>
      <p class="helper">This stays in your browser.</p>
      <Skeleton height="120px" radius="var(--radius-lg)" />
    </section>
  {:else if step === "password" || step === "wrong-password"}
    <form class="panel" onsubmit={(event) => void onUnlock(event)} novalidate>
      <h2 class="title">{step === "wrong-password" ? "That password didn't open the PDF" : "This PDF is locked"}</h2>
      <p class="helper">{fileName}. Enter the PDF password. It is only used here and is not saved.</p>
      <Field label="PDF password" type="password" bind:value={password} error={step === "wrong-password" ? "Try the password from your bank statement email." : undefined} />
      <div class="actions">
        <Button type="submit" size="m">Unlock and read</Button>
        <Button variant="ghost" size="m" onclick={reset}>Choose another file</Button>
      </div>
    </form>
  {:else if step === "unsupported"}
    <section class="panel" role="status">
      <h2 class="title">This statement format isn't supported yet</h2>
      <p class="helper">Ftracker reads {supported}. Nothing was sent to your phone.</p>
      <div class="actions"><Button variant="secondary" size="m" onclick={reset}>Choose another file</Button></div>
    </section>
  {:else if step === "error"}
    <section class="panel" role="alert">
      <h2 class="title">Could not read this PDF</h2>
      <p class="helper">{errorText}</p>
      <div class="actions"><Button variant="secondary" size="m" onclick={reset}>Choose another file</Button></div>
    </section>
  {:else if step === "preview" && parsed !== null}
    <section class="panel" aria-labelledby="preview-title">
      <h2 id="preview-title" class="title">{parsed.productLabel} · {parsed.periodLabel}</h2>
      <p class="helper">{fileName}</p>
      <dl class="facts">
        <div><dt>Transactions</dt><dd class="tabular">{totals.count}</dd></div>
        <div><dt>Money out</dt><dd class="tabular">{formatInrMajor(totals.out)}</dd></div>
        <div><dt>Money in</dt><dd class="tabular">{formatInrMajor(totals.inward)}</dd></div>
        {#if parsed.statementToEpochMs !== null}
          <div><dt>Statement to</dt><dd class="tabular">{formatDateOnly(parsed.statementToEpochMs)}</dd></div>
        {/if}
      </dl>
      {#if !parsed.balanceChainOk}
        <p class="warn" role="status">The balances don't line up. Check the rows before you import.</p>
      {/if}
      {#each parsed.warnings as warning}
        <p class="helper">{warning}</p>
      {/each}
      <Select id="import-account" label="Import into" value={selectedAccountId} options={accountOptions} onchange={(next: string) => (selectedAccountId = next)} helper={rewardsSaved ? "Cashback and points on this statement will be saved to this card." : undefined} />
      {#if errorText}<p class="warn" role="alert">{errorText}</p>{/if}
      <p class="helper">An import can't be undone in one step. Check the account above first.</p>
      <div class="actions">
        <Button size="l" onclick={() => void doImport()}>Import {totals.count} rows</Button>
        <Button variant="ghost" size="m" onclick={reset}>Cancel</Button>
      </div>
    </section>
  {:else if step === "importing"}
    <section class="panel" aria-busy="true" aria-live="polite">
      <h2 class="title">Importing…</h2>
      <p class="helper">Sending the rows to your phone. Keep Sync Mode on.</p>
      <Skeleton height="96px" radius="var(--radius-lg)" />
    </section>
  {:else if step === "done" && result !== null}
    <section class="panel" role="status" aria-labelledby="done-title">
      <h2 id="done-title" class="title">Statement imported</h2>
      <dl class="facts">
        <div><dt>Matched to alerts</dt><dd class="tabular">{result.matched}</dd></div>
        <div><dt>Added</dt><dd class="tabular">{result.inserted}</dd></div>
        <div><dt>Already imported</dt><dd class="tabular">{result.skippedDuplicate}</dd></div>
      </dl>
      <p class="helper">Matched rows were already on your phone. Added rows are new spends from this statement.</p>
      <div class="actions">
        {#if resultAccountId !== null}
          <Button size="m" onclick={() => navigate({ name: "card", accountId: resultAccountId ?? "" })}>Open account</Button>
        {/if}
        <Button variant="ghost" size="m" onclick={reset}>Import another</Button>
      </div>
    </section>
  {/if}
</div>

<style>
  .page {
    display: grid;
    gap: var(--space-16);
    max-width: 640px;
  }

  .back {
    color: var(--v3-text-2);
    font: var(--v3-type-label-m);
    text-decoration: none;
    justify-self: start;
  }

  .panel {
    display: grid;
    gap: var(--space-16);
    padding: var(--space-24);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-xl);
    background: var(--v3-surface-1);
  }

  .title,
  .helper,
  .warn {
    margin: 0;
  }

  .title {
    font: var(--v3-type-title-m);
  }

  .helper {
    color: var(--v3-text-3);
    font: var(--v3-type-body-s);
  }

  .warn {
    color: var(--v3-text-1);
    font: var(--v3-type-body-m);
  }

  .facts {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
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

  .actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-8);
  }

  .pick input {
    font: var(--v3-type-body-m);
    color: var(--v3-text-2);
  }

  .sr-only {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip: rect(0 0 0 0);
  }
</style>
