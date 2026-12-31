<script lang="ts">
  import { detailsFromAccount, validateAccountForm, type AccountFormField, type AccountKindChoice } from "../../accounts/accountForm";
  import { saveAccount } from "../../accounts/accountActions";
  import type { AccountDetails } from "../../api/parity/accounts";
  import type { SyncAccount } from "../../api/types";
  import { ledger } from "../../store/ledger.svelte";
  import Button from "../ds/Button.svelte";
  import Field from "../ds/Field.svelte";
  import Select from "../ds/Select.svelte";
  import SidePanel from "../ds/SidePanel.svelte";
  import Switch from "../ds/Switch.svelte";

  type Props = {
    mode: "add" | "edit" | "approve";
    account: SyncAccount | null;
    onclose: () => void;
    onreject?: () => void;
  };

  let { mode, account, onclose, onreject }: Props = $props();

  const KIND_OPTIONS = [
    { value: "CREDIT_CARD", label: "Credit card" },
    { value: "DEBIT_CARD", label: "Debit card" },
    { value: "BANK", label: "Bank account" },
  ] as const;

  const initial = (source: SyncAccount | null = account): {
    displayName: string;
    bankCode: string;
    kind: AccountKindChoice;
    lastDigits: string;
    creditLimitText: string;
    statementDayText: string;
    utilizationText: string;
    isArchived: boolean;
  } => {
    if (source === null) {
      return {
        displayName: "",
        bankCode: "",
        kind: "CREDIT_CARD",
        lastDigits: "",
        creditLimitText: "",
        statementDayText: "",
        utilizationText: "",
        isArchived: false,
      };
    }
    return {
      displayName: source.displayName,
      bankCode: source.bankCode ?? "",
      kind: source.kind as AccountKindChoice,
      lastDigits: source.lastDigits ?? "",
      creditLimitText: source.creditLimitMinor === null ? "" : String(source.creditLimitMinor / 100),
      statementDayText: source.statementDay == null ? "" : String(source.statementDay),
      utilizationText: source.utilizationTargetPercent === undefined ? "" : String(source.utilizationTargetPercent),
      isArchived: source.isArchived,
    };
  };

  let form = $state(initial());
  // The version the form was filled from: saving over a newer phone edit must conflict.
  // svelte-ignore state_referenced_locally
  let opened: SyncAccount | null = account;
  let errors = $state<Partial<Record<AccountFormField, string>>>({});
  let isSaving = $state(false);

  const isCard: boolean = $derived(form.kind === "CREDIT_CARD");
  const title: string = $derived(
    mode === "add" ? "Add an account" : mode === "approve" ? "Approve card" : form.kind === "BANK" ? "Edit account" : "Edit card",
  );
  const submitLabel: string = $derived(
    mode === "add" ? "Add account" : mode === "approve" ? "Approve card" : "Save changes",
  );

  async function onSubmit(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    if (isSaving) return;
    const result = validateAccountForm({
      ...form,
      isApproved: mode === "edit" ? (account?.isApproved ?? true) : true,
      rewardBaseBps: account?.rewardBaseBps ?? null,
      colorHex: account?.colorHex ?? null,
    });
    errors = result.errors;
    if (result.details === null) return;
    isSaving = true;
    try {
      if (mode === "add") {
        await addAccount(result.details);
      } else if (opened !== null) {
        await updateAccount(opened, result.details);
      }
    } finally {
      isSaving = false;
    }
  }

  async function addAccount(details: Omit<AccountDetails, "updatedAtEpochMs">): Promise<void> {
    const id: string | null = await ledger.createAccount({
      displayName: details.displayName,
      kind: details.kind,
      bankCode: details.bankCode,
      lastDigits: details.lastDigits,
      creditLimitMinor: details.creditLimitMinor,
      rewardBaseBps: null,
    });
    const created: SyncAccount | undefined = id === null ? undefined : ledger.accounts.get(id);
    if (created !== undefined && (details.statementDay !== null || details.utilizationTargetPercent !== null)) {
      await saveAccount(created, details, "Card added");
    }
    if (id !== null) onclose();
  }

  async function updateAccount(current: SyncAccount, details: Omit<AccountDetails, "updatedAtEpochMs">): Promise<void> {
    const wasArchived: boolean = current.isArchived;
    const message: string =
      mode === "approve" ? "Card approved" : details.isArchived && !wasArchived ? "Card archived" : !details.isArchived && wasArchived ? "Card restored" : "Changes saved";
    const undo =
      details.isArchived && !wasArchived
        ? {
            label: "Undo",
            run: (): void => {
              const latest: SyncAccount | undefined = ledger.accounts.get(current.id);
              if (latest !== undefined) void saveAccount(latest, detailsFromAccount(current, details.utilizationTargetPercent), "Card restored");
            },
          }
        : undefined;
    const saved: boolean = await saveAccount(current, { ...details, isApproved: true }, message, undo);
    if (saved) {
      onclose();
      return;
    }
    const latest: SyncAccount | undefined = ledger.accounts.get(current.id);
    if (latest !== undefined && latest.updatedAtEpochMs !== current.updatedAtEpochMs) {
      // The phone changed it: show its values so the next save is based on them.
      opened = latest;
      form = initial(latest);
    }
  }
</script>

<SidePanel open title={title} {onclose}>
  <form id="account-form" class="form" onsubmit={(event) => void onSubmit(event)} novalidate>
    <Field label="Display name" bind:value={form.displayName} helper="Shown on cards and in lists." error={errors.displayName} />
    <Field label="Bank or card company" bind:value={form.bankCode} placeholder="e.g. HDFC" error={errors.bankCode} />
    <Select id="account-kind" label="Type" bind:value={form.kind} options={KIND_OPTIONS} />
    <Field label="Last digits" bind:value={form.lastDigits} inputmode="numeric" error={errors.lastDigits} />
    {#if isCard}
      <Field label="Credit limit" prefix="₹" inputmode="decimal" bind:value={form.creditLimitText} error={errors.creditLimit} helper="Needed to see what is free on this card." />
      <Field label="Bill day" inputmode="numeric" bind:value={form.statementDayText} error={errors.statementDay} helper="The day the statement closes (1–31). Blank keeps what the phone has." />
      <Field label="Usage target (%)" inputmode="numeric" bind:value={form.utilizationText} error={errors.utilization} helper="Shows a cue above this share of the limit. 0 turns it off." />
    {/if}
    {#if mode === "edit"}
      <div class="row">
        <div>
          <p class="label">Archived</p>
          <p class="helper">Hidden from the main list. Its spends stay counted.</p>
        </div>
        <Switch label="Archived" bind:checked={form.isArchived} />
      </div>
    {/if}
  </form>

  {#snippet footer()}
    {#if mode === "approve" && onreject}
      <Button variant="ghost" size="m" onclick={onreject}>Not mine</Button>
    {/if}
    <Button variant="secondary" size="m" onclick={onclose}>Cancel</Button>
    <Button type="submit" form="account-form" size="m" loading={isSaving}>
      {submitLabel}
    </Button>
  {/snippet}
</SidePanel>

<style>
  .form {
    display: grid;
    gap: var(--space-16);
    padding: var(--space-8) 0 var(--space-16);
  }

  .row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-16);
  }

  .label {
    margin: 0;
    font: var(--v3-type-label-m);
  }

  .helper {
    margin: 0;
    color: var(--v3-text-3);
    font: var(--v3-type-body-s);
  }
</style>
