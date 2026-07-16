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
    const limitText: string = String(creditLimitMajor ?? "").trim();
    let creditLimitMinor: number | null = null;
    if (limitText !== "") {
      const major: number = Number(limitText);
      if (!Number.isFinite(major) || major < 0) {
        return;
      }
      creditLimitMinor = Math.round(major * 100);
    }
    const bpsText: string = String(rewardBaseBps ?? "").trim();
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

<form class="form panel" onsubmit={(event) => void onSubmit(event)}>
  <label class="field">
    Display name
    <input type="text" bind:value={displayName} required maxlength="80" />
  </label>
  <label class="field">
    Credit limit (₹)
    <input type="number" min="0" step="1" bind:value={creditLimitMajor} placeholder="Optional" />
  </label>
  <label class="field">
    Reward rate (bps)
    <input type="number" min="0" step="1" bind:value={rewardBaseBps} placeholder="e.g. 100 = 1%" />
  </label>
  <label class="check">
    <input type="checkbox" bind:checked={isArchived} />
    Archived
  </label>
  <button
    type="submit"
    class="btn btn-primary"
    disabled={isSaving || displayName.trim().length === 0}
  >
    {isSaving ? "Saving…" : "Save card"}
  </button>
</form>

<style>
  .form {
    display: grid;
    gap: calc(var(--space) * 1.5);
    max-width: 28rem;
  }

  .check {
    display: flex;
    align-items: center;
    gap: var(--space);
    min-height: 44px;
    color: var(--brand-on-surface-variant);
    font-size: 0.9rem;
  }

  .btn-primary {
    justify-self: start;
  }
</style>
