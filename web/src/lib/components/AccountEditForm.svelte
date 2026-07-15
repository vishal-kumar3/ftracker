<script lang="ts">
  import type { SyncAccount } from "../api/types";
  import { ledger } from "../store/ledger.svelte";

  type Props = {
    account: SyncAccount;
  };

  let { account }: Props = $props();

  let displayName = $state("");
  let creditLimitMajor = $state("");
  let rewardBaseBps = $state("");
  let isArchived = $state(false);
  let isSaving = $state(false);
  let syncedId = $state<string | null>(null);

  $effect(() => {
    if (syncedId === account.id) {
      return;
    }
    displayName = account.displayName;
    creditLimitMajor =
      account.creditLimitMinor !== null ? String(account.creditLimitMinor / 100) : "";
    rewardBaseBps = account.rewardBaseBps !== null ? String(account.rewardBaseBps) : "";
    isArchived = account.isArchived;
    syncedId = account.id;
  });

  async function onSubmit(event: Event): Promise<void> {
    event.preventDefault();
    const name: string = displayName.trim();
    if (name.length === 0 || isSaving) {
      return;
    }
    const limitText: string = creditLimitMajor.trim();
    let creditLimitMinor: number | null = null;
    if (limitText !== "") {
      const major: number = Number(limitText);
      if (!Number.isFinite(major) || major < 0) {
        return;
      }
      creditLimitMinor = Math.round(major * 100);
    }
    const bpsText: string = rewardBaseBps.trim();
    let rewardBps: number | null = null;
    if (bpsText !== "") {
      const parsed: number = Number(bpsText);
      if (!Number.isFinite(parsed) || parsed < 0) {
        return;
      }
      rewardBps = Math.round(parsed);
    }
    isSaving = true;
    try {
      await ledger.updateAccount(account.id, {
        displayName: name,
        creditLimitMinor,
        rewardBaseBps: rewardBps,
        rewardCategoryJson: account.rewardCategoryJson,
        colorHex: account.colorHex,
        isArchived,
        isApproved: account.isApproved,
      });
    } finally {
      isSaving = false;
    }
  }
</script>

<form class="form" onsubmit={(event) => void onSubmit(event)}>
  <label>
    <span>Display name</span>
    <input type="text" bind:value={displayName} required maxlength="80" />
  </label>
  <label>
    <span>Credit limit (₹)</span>
    <input type="number" min="0" step="1" bind:value={creditLimitMajor} placeholder="Optional" />
  </label>
  <label>
    <span>Reward rate (bps)</span>
    <input type="number" min="0" step="1" bind:value={rewardBaseBps} placeholder="e.g. 100 = 1%" />
  </label>
  <label class="check">
    <input type="checkbox" bind:checked={isArchived} />
    <span>Archived</span>
  </label>
  <button type="submit" disabled={isSaving || displayName.trim().length === 0}>
    {isSaving ? "Saving…" : "Save card"}
  </button>
</form>

<style>
  .form {
    display: grid;
    gap: calc(var(--space) * 1.5);
    max-width: 28rem;
  }

  label {
    display: grid;
    gap: calc(var(--space) * 0.5);
  }

  label span {
    color: var(--brand-on-surface-variant);
    font-size: 0.85rem;
  }

  input[type="text"],
  input[type="number"] {
    padding: calc(var(--space) * 1.25) calc(var(--space) * 1.5);
    border: 1px solid var(--border);
    border-radius: 4px;
    background: var(--brand-surface);
    color: inherit;
    font: inherit;
  }

  .check {
    grid-template-columns: auto 1fr;
    align-items: center;
    gap: var(--space);
  }

  button {
    justify-self: start;
    padding: calc(var(--space) * 1.25) calc(var(--space) * 2);
    border: none;
    border-radius: 4px;
    background: var(--brand-primary);
    color: var(--brand-on-primary, #fff);
    font: inherit;
  }

  button:disabled {
    opacity: 0.6;
  }
</style>
