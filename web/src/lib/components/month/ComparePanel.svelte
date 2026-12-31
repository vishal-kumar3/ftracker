<script lang="ts">
  import type { CompareWith } from "../../analytics/monthReport";
  import type { SyncAccount } from "../../api/types";
  import Button from "../ds/Button.svelte";
  import Chip from "../ds/Chip.svelte";
  import SidePanel from "../ds/SidePanel.svelte";
  import Switch from "../ds/Switch.svelte";

  type Props = {
    compareWith: CompareWith;
    sameDays: boolean;
    accountId: string;
    accounts: readonly SyncAccount[];
    onchange: (next: { compareWith: CompareWith; sameDays: boolean; accountId: string }) => void;
    onclose: () => void;
  };

  let { compareWith, sameDays, accountId, accounts, onchange, onclose }: Props = $props();
</script>

<SidePanel open title="Compare" onclose={onclose}>
  <div class="body">
    <p class="intro">Pick what this month is held against.</p>

    <section class="group" aria-labelledby="compare-with-label">
      <h3 id="compare-with-label">Compare with</h3>
      <div class="chips">
        <Chip selected={compareWith === "month_before"} onclick={() => onchange({ compareWith: "month_before", sameDays, accountId })}>
          Month before
        </Chip>
        <Chip selected={compareWith === "same_month_last_year"} onclick={() => onchange({ compareWith: "same_month_last_year", sameDays, accountId })}>
          Same month last year
        </Chip>
      </div>
    </section>

    <section class="group" aria-labelledby="accounts-label">
      <h3 id="accounts-label">Accounts</h3>
      <div class="chips">
        <Chip selected={accountId === ""} onclick={() => onchange({ compareWith, sameDays, accountId: "" })}>All, with cash</Chip>
        {#each accounts as account (account.id)}
          <Chip selected={accountId === account.id} onclick={() => onchange({ compareWith, sameDays, accountId: account.id })}>
            {account.displayName}
          </Chip>
        {/each}
      </div>
    </section>

    <div class="same-days">
      <Switch
        checked={sameDays}
        label="Same days so far"
        onchange={(value: boolean) => onchange({ compareWith, sameDays: value, accountId })}
      />
      <p class="hint">Compare only as many days as this month has so far.</p>
    </div>
  </div>

  {#snippet footer()}
    <Button variant="primary" size="l" onclick={onclose}>Done</Button>
  {/snippet}
</SidePanel>

<style>
  .body {
    display: grid;
    gap: var(--space-24);
    align-content: start;
  }

  .intro,
  .hint {
    margin: 0;
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }

  .hint {
    font: var(--v3-type-body-s);
  }

  .group {
    display: grid;
    gap: var(--space-12);
  }

  .group h3 {
    margin: 0;
    font: var(--v3-type-title-m);
  }

  .chips {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-8);
  }

  .same-days {
    display: grid;
    gap: var(--space-8);
    padding: var(--space-16);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-lg);
  }
</style>
