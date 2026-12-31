<script lang="ts">
  import { formatInrWhole } from "../../format/money";
  import Icon from "./Icon.svelte";
  import { categoryVisual } from "./logic";

  type Props = {
    merchant: string;
    sub: string;
    categoryId: string | null;
    amountMinor: number;
    /** "in" is a credit (refund, cashback): shown with a plus sign and the positive colour. */
    flow?: "out" | "in";
    selected?: boolean;
    onopen?: () => void;
  };

  let { merchant, sub, categoryId, amountMinor, flow = "out", selected = false, onopen }: Props = $props();

  const visual = $derived(categoryVisual(categoryId));
  const amount: string = $derived(
    flow === "in" ? `+${formatInrWhole(amountMinor)}` : formatInrWhole(amountMinor),
  );
</script>

<button type="button" class="row" class:selected aria-current={selected ? "true" : undefined} onclick={() => onopen?.()}>
  <span class="glyph" style:color={visual.fg} style:background={visual.bg} aria-hidden="true">
    <Icon name={visual.icon} size="sm" />
  </span>
  <span class="text">
    <span class="merchant">{merchant}</span>
    <span class="sub">{sub}</span>
  </span>
  <span class="amount" class:credit={flow === "in"}>{amount}</span>
</button>

<style>
  .row {
    display: grid;
    grid-template-columns: var(--space-40) minmax(0, 1fr) auto;
    align-items: center;
    gap: var(--space-12);
    width: 100%;
    min-height: var(--space-64);
    padding: var(--space-12) var(--space-16);
    border: 0;
    border-radius: var(--radius-md);
    background: transparent;
    color: var(--v3-text-1);
    font: inherit;
    text-align: left;
    cursor: pointer;
  }

  .row:hover {
    background: var(--v3-surface-2);
  }

  .row.selected {
    background: var(--v3-surface-3);
  }

  .row:focus-visible {
    outline: 2px solid var(--c-focus-ring);
    outline-offset: -2px;
  }

  .glyph {
    display: grid;
    place-items: center;
    width: var(--space-40);
    height: var(--space-40);
    border-radius: var(--radius-full);
  }

  .text {
    display: grid;
    min-width: 0;
    gap: var(--space-2);
  }

  .merchant {
    overflow: hidden;
    font: var(--v3-type-body-l);
    letter-spacing: var(--v3-track-body-l);
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .sub {
    overflow: hidden;
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .amount {
    font: var(--v3-type-amount-m);
    letter-spacing: var(--v3-track-amount-m);
    font-variant-numeric: tabular-nums;
    white-space: nowrap;
  }

  .amount.credit {
    color: var(--v3-state-positive);
  }
</style>
