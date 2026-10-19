<script lang="ts">
  import AmountText from "./AmountText.svelte";
  import Icon from "./Icon.svelte";
  import { UNCATEGORISED, amountParts, categoryVisual, joinLabel, type Visual } from "./logic";

  type Kind = "default" | "credit" | "refund" | "duplicate" | "unknown" | "pending";

  type Props = {
    kind: Kind;
    merchant: string;
    meta: string;
    amountMinor: number;
    categoryId: string | null;
    categoryLabel: string;
    onopen?: (event: MouseEvent) => void;
    onaddmerchant?: (event: MouseEvent) => void;
  };

  let { kind, merchant, meta, amountMinor, categoryId, categoryLabel, onopen, onaddmerchant }: Props = $props();

  const title: string = $derived(merchant);
  const visual: Visual = $derived.by(() => {
    if (kind === "duplicate") {
      return { icon: "layers", fg: "var(--c-status-duplicate)", bg: "var(--c-status-duplicate-subtle)" };
    }
    if (kind === "unknown") {
      return { icon: "circle-dashed", fg: "var(--c-text-tertiary)", bg: "var(--c-surface-sunken)" };
    }
    if (kind === "pending") return UNCATEGORISED;
    return categoryVisual(categoryId);
  });
  const caption: string = $derived.by(() => {
    if (kind === "credit") return "Income · not spend";
    if (kind === "refund") return "Refund · reduces spend";
    if (kind === "duplicate") return "Not counted · possible duplicate";
    if (kind === "pending") return "Needs review";
    if (kind === "unknown") return "Add merchant";
    return categoryLabel;
  });
  const captionColor: string = $derived.by(() => {
    if (kind === "default") return visual.fg;
    if (kind === "duplicate") return "var(--c-status-duplicate)";
    if (kind === "pending" || kind === "unknown") return "var(--c-accent-default)";
    return "var(--c-text-tertiary)";
  });
  const amountTone = $derived(kind === "credit" || kind === "refund" ? "credit" : "debit");
  const spoken: string = $derived(amountParts(amountMinor, amountTone, true).label);
  const rowLabel: string = $derived(joinLabel([title, spoken, kind === "unknown" ? null : caption, meta]));
</script>

<div class="row">
  <span class="tile" style:color={visual.fg} style:background={visual.bg} aria-hidden="true">
    <Icon name={visual.icon} />
  </span>
  <div class="copy">
    <button type="button" class="title text-title-s" aria-label={rowLabel} onclick={onopen}>{title}</button>
    <p class="meta text-body-s">{meta}</p>
  </div>
  <div class="trail">
    <AmountText {amountMinor} tone={amountTone} size="s" signed struck={kind === "duplicate"} />
    {#if kind === "unknown"}
      <button type="button" class="add text-label-s" onclick={onaddmerchant}>Add merchant</button>
    {:else}
      <span class="caption text-label-s" style:color={captionColor}>{caption}</span>
    {/if}
  </div>
</div>

<style>
  .row {
    position: relative;
    display: grid;
    grid-template-columns: auto 1fr auto;
    gap: var(--space-12);
    align-items: center;
    min-height: var(--space-64);
    padding: var(--space-12) var(--space-16);
    color: var(--c-text-primary);
  }
  .tile {
    display: grid;
    place-items: center;
    width: var(--comp-tile-lg);
    height: var(--comp-tile-lg);
    border-radius: var(--radius-md);
  }
  .copy { min-width: 0; }
  .title {
    position: static;
    padding: 0;
    border: 0;
    background: transparent;
    color: inherit;
    font: inherit;
    text-align: left;
    cursor: pointer;
  }
  .title::after {
    content: "";
    position: absolute;
    inset: 0;
  }
  .title:focus-visible {
    outline: var(--comp-stroke-focus) solid var(--c-focus-ring);
    outline-offset: var(--space-2);
  }
  .meta { margin: var(--space-2) 0 0; color: var(--c-text-tertiary); }
  .trail { display: flex; flex-direction: column; align-items: flex-end; gap: var(--space-2); }
  .add {
    position: relative;
    z-index: 1;
    padding: 0;
    border: 0;
    background: transparent;
    color: var(--c-accent-default);
    font: inherit;
    cursor: pointer;
  }
  .add:focus-visible {
    outline: var(--comp-stroke-focus) solid var(--c-focus-ring);
    outline-offset: var(--space-2);
  }
</style>
