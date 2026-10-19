<script lang="ts">
  import type { Snippet } from "svelte";
  import AmountText from "./AmountText.svelte";
  import BankMark from "./BankMark.svelte";
  import Button from "./Button.svelte";
  import Field from "./Field.svelte";
  import Pill from "./Pill.svelte";

  type Props = {
    kind: "default" | "duplicate" | "credit" | "unknown";
    bankCode: string | null;
    accountLabel: string;
    timeLabel: string;
    amountMinor: number;
    merchant: string;
    meta: string;
    rawAlert?: string;
    alertSource?: string;
    alertExpanded?: boolean;
    duplicateBody?: string;
    creditPillText?: string;
    merchantName?: string;
    onkeepboth?: (event: MouseEvent) => void;
    ondiscardduplicate?: (event: MouseEvent) => void;
    actions?: Snippet;
  };

  let {
    kind,
    bankCode,
    accountLabel,
    timeLabel,
    amountMinor,
    merchant,
    meta,
    rawAlert,
    alertSource,
    alertExpanded = $bindable(false),
    duplicateBody,
    creditPillText,
    merchantName = $bindable(""),
    onkeepboth,
    ondiscardduplicate,
    actions,
  }: Props = $props();

  const alertId: string = $props.id();
  const tone = $derived(kind === "credit" ? "credit" : "debit");
</script>

<article class="card">
  <header class="head">
    <BankMark {bankCode} size="md" />
    <div class="who">
      <p class="text-title-s">{accountLabel}</p>
      <p class="time text-body-s">{timeLabel}</p>
    </div>
    <AmountText {amountMinor} {tone} size="m" signed />
  </header>

  {#if kind === "unknown"}
    <p class="prompt text-display-italic">Who was this?</p>
    <Field label="Merchant name" bind:value={merchantName} placeholder="Merchant" />
  {:else}
    <h3 class="merchant text-title-m">{merchant}</h3>
    <p class="body text-body-s">{meta}</p>
  {/if}

  {#if kind === "duplicate"}
    <Pill tone="duplicate" label="Possible duplicate" />
    {#if duplicateBody}<p class="body text-body-m">{duplicateBody}</p>{/if}
    <div class="pair">
      <Button variant="secondary" size="m" onclick={onkeepboth}>Keep both</Button>
      <Button variant="danger" size="m" onclick={ondiscardduplicate}>Discard this one</Button>
    </div>
  {/if}

  {#if kind === "credit" && creditPillText?.trim()}
    <Pill tone="credit" label={creditPillText} />
  {/if}

  {#if rawAlert}
    <button
      type="button"
      class="alert text-label-m"
      aria-expanded={alertExpanded}
      aria-controls={alertId}
      onclick={() => (alertExpanded = !alertExpanded)}
    >
      Original alert
    </button>
    {#if alertExpanded}
      <div id={alertId} class="raw">
        <p class="text-body-s">{rawAlert}</p>
        {#if alertSource}<p class="src text-caption">{alertSource}</p>{/if}
      </div>
    {/if}
  {/if}

  {#if actions}
    <div class="tray">{@render actions()}</div>
  {/if}
</article>

<style>
  .card {
    display: flex;
    flex-direction: column;
    gap: var(--space-12);
    padding: var(--space-20);
    border-radius: var(--comp-radius-card);
    background: var(--c-surface-raised);
    box-shadow: var(--elevation-2);
    color: var(--c-text-primary);
  }
  .head { display: flex; align-items: center; gap: var(--space-12); }
  .who { flex: 1; min-width: 0; }
  .who p, .body, .prompt { margin: 0; }
  .time, .body { color: var(--c-text-tertiary); }
  .merchant { margin: 0; }
  .prompt { color: var(--c-text-secondary); }
  .pair { display: flex; flex-wrap: wrap; gap: var(--space-8); }
  .alert {
    align-self: flex-start;
    min-height: var(--size-touch-min);
    padding: 0;
    border: 0;
    background: transparent;
    color: var(--c-accent-default);
    cursor: pointer;
    font: inherit;
  }
  .alert:focus-visible, .raw:focus-visible {
    outline: var(--comp-stroke-focus) solid var(--c-focus-ring);
    outline-offset: var(--space-2);
  }
  .raw {
    margin: 0;
    padding: var(--space-12);
    border-radius: var(--radius-sm);
    background: var(--c-surface-sunken);
  }
  .src { margin: var(--space-8) 0 0; color: var(--c-text-tertiary); }
  .tray {
    display: flex;
    gap: var(--space-8);
    position: sticky;
    bottom: 0;
    padding-top: var(--space-8);
    background: var(--c-surface-raised);
  }
</style>
