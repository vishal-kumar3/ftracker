<script lang="ts">
  import { mergeAccountInto } from "../../accounts/accountActions";
  import type { SyncAccount } from "../../api/types";
  import Button from "../ds/Button.svelte";
  import Select from "../ds/Select.svelte";
  import SidePanel from "../ds/SidePanel.svelte";

  type Props = {
    source: SyncAccount;
    candidates: readonly SyncAccount[];
    onclose: () => void;
  };

  let { source, candidates, onclose }: Props = $props();

  let targetId = $state("");
  let isSaving = $state(false);

  const options = $derived(candidates.map((account) => ({ value: account.id, label: account.displayName })));
  const target: SyncAccount | undefined = $derived(candidates.find((account) => account.id === targetId));

  async function onMerge(): Promise<void> {
    if (target === undefined || isSaving) return;
    isSaving = true;
    try {
      if (await mergeAccountInto(source, target.id)) onclose();
    } finally {
      isSaving = false;
    }
  }
</script>

<SidePanel open title="Merge cards" {onclose}>
  <div class="body">
    {#if candidates.length === 0}
      <p class="copy">There is no other card of this type to merge into.</p>
    {:else}
      <p class="copy">
        Moves the spends and statements of <strong>{source.displayName}</strong> onto the card you pick. The card
        is then removed. Merging cannot be undone.
      </p>
      <Select id="merge-target" label="Merge into" value={targetId} {options} onchange={(next: string) => (targetId = next)} helper="Choose the card to keep." />
    {/if}
  </div>

  {#snippet footer()}
    <Button variant="secondary" size="m" onclick={onclose}>Cancel</Button>
    {#if candidates.length > 0}
      <Button variant="danger" size="m" loading={isSaving} disabled={target === undefined} onclick={() => void onMerge()}>
        {target === undefined ? "Merge cards" : `Merge into ${target.displayName}`}
      </Button>
    {/if}
  {/snippet}
</SidePanel>

<style>
  .body {
    display: grid;
    gap: var(--space-16);
    padding: var(--space-8) 0 var(--space-16);
  }

  .copy {
    margin: 0;
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }
</style>
