<script lang="ts">
  import { onMount } from "svelte";
  import { inbox } from "../../inbox/inbox.svelte";
  import type { DateWindow } from "../../inbox/inboxLogic";
  import { hrefFor } from "../../router";
  import { ledger } from "../../store/ledger.svelte";
  import Button from "../ds/Button.svelte";
  import Segmented from "../ds/Segmented.svelte";
  import Select from "../ds/Select.svelte";
  import SidePanel from "../ds/SidePanel.svelte";
  import Switch from "../ds/Switch.svelte";

  type Props = { kind: "options" | "filters" };

  let { kind }: Props = $props();

  const WINDOWS: readonly { value: DateWindow; label: string }[] = [
    { value: "all", label: "All time" },
    { value: "today", label: "Today" },
    { value: "week", label: "7 days" },
    { value: "month", label: "This month" },
  ];
  const accountOptions = $derived([
    { value: "", label: "All cards and accounts" },
    ...ledger.approvedAccounts.map((account) => ({ value: account.id, label: account.displayName })),
  ]);

  onMount(() => {
    if (kind === "options") void inbox.loadSettings();
  });
</script>

{#if kind === "options"}
  <SidePanel open title="Inbox options" onclose={() => inbox.close()}>
    <div class="stack">
      <section class="block">
        <h3 class="text-title-s">Notification settings</h3>
        <p class="text-body-s">Only on your phone. Notification access and battery settings are there.</p>
      </section>

      <section class="block">
        <h3 class="text-title-s">Check alerts again</h3>
        <p class="text-body-s">Reads the alerts we could not read once more, with the formats you have taught.</p>
        <Button variant="secondary" size="m" onclick={() => void inbox.reparse()}>Check alerts again</Button>
      </section>

      <section class="block">
        <Switch
          label="Auto-file familiar spends"
          labelVisible
          checked={inbox.autoFile ?? false}
          disabled={inbox.autoFile === null}
          onchange={(isOn) => void inbox.setAutoFile(isOn)}
        />
        <p class="text-body-s">Spends from payees you already know go straight to your spends, tagged as auto-filed.</p>
      </section>

      <section class="block">
        <h3 class="text-title-s">CSV export and import</h3>
        <p class="text-body-s">Download your spends or add a Ftracker CSV in Settings.</p>
        <a class="text-label-m" href={hrefFor({ name: "settings" })} onclick={() => inbox.close()}>Open Settings</a>
      </section>

      <section class="block danger">
        <h3 class="text-title-s">Clear the Inbox</h3>
        <p class="text-body-s">Removes every alert in the Inbox. This cannot be undone.</p>
        <Button variant="danger" size="m" onclick={() => inbox.open({ kind: "clear" })}>Clear Inbox</Button>
      </section>
    </div>
  </SidePanel>
{:else}
  <SidePanel open title="Filters" onclose={() => inbox.close()}>
    <div class="stack">
      <Select id="inbox-filter-account" label="Account" value={inbox.accountId} options={accountOptions} onchange={(value) => (inbox.accountId = value)} />
      <Segmented label="Date" options={WINDOWS} value={inbox.dateWindow} onchange={(value) => (inbox.dateWindow = value)} />
      <p class="text-body-s">Days follow Indian time (IST).</p>
    </div>
    {#snippet footer()}
      <Button variant="primary" size="m" onclick={() => inbox.close()}>Done</Button>
    {/snippet}
  </SidePanel>
{/if}

<style>
  .stack {
    display: grid;
    gap: var(--space-16);
  }

  .block {
    display: grid;
    gap: var(--space-8);
    padding: var(--space-16) var(--space-20);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--comp-radius-card);
    background: var(--v3-surface-1);
  }

  .block h3,
  .block p {
    margin: 0;
  }

  .danger h3 {
    color: var(--c-status-overdue);
  }
</style>
