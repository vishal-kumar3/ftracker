<script lang="ts">
  import { categoryVisual } from "./logic";
  import Icon from "./Icon.svelte";

  type Props = {
    categoryId: string | null;
    label: string;
    selected?: boolean;
    /** Custom category emoji (Figma Category=Custom, Glyph=Emoji); replaces the icon. */
    emoji?: string | null;
    onclick?: (event: MouseEvent) => void;
  };

  let { categoryId, label, selected = false, emoji = null, onclick }: Props = $props();

  const visual = $derived(categoryVisual(categoryId));
  const uncategorised: boolean = $derived(categoryId === null);
</script>

{#if onclick}
  <button
    type="button"
    class="chip"
    class:dashed={uncategorised}
    class:selected
    aria-pressed={selected}
    style:color={selected ? "var(--c-accent-on-subtle)" : visual.fg}
    style:background={selected ? "var(--c-accent-subtle)" : visual.bg}
    {onclick}
  >
    {#if emoji}<span aria-hidden="true">{emoji}</span>{:else}<Icon name={visual.icon} size="sm" />{/if}
    <span class="text-label-m">{label}</span>
  </button>
{:else}
  <span
    class="chip"
    class:dashed={uncategorised}
    style:color={visual.fg}
    style:background={visual.bg}
  >
    {#if emoji}<span aria-hidden="true">{emoji}</span>{:else}<Icon name={visual.icon} size="sm" />{/if}
    <span class="text-label-m">{label}</span>
  </span>
{/if}

<style>
  .chip {
    position: relative;
    display: inline-flex;
    align-items: center;
    gap: var(--space-8);
    min-height: var(--comp-pill-height);
    padding-inline: var(--space-12);
    border: 1px solid transparent;
    border-radius: var(--radius-full);
    color: var(--c-text-primary);
    font: inherit;
  }
  button.chip { cursor: pointer; }
  button.chip:focus-visible {
    outline: var(--comp-stroke-focus) solid var(--c-focus-ring);
    outline-offset: var(--space-2);
  }
  button.chip::after {
    content: "";
    position: absolute;
    left: 0;
    right: 0;
    top: 50%;
    height: var(--size-touch-min);
    transform: translateY(-50%);
  }
  .dashed { border-style: dashed; border-color: var(--c-border-strong); }
  .selected { border-color: var(--c-accent-default); color: var(--c-accent-on-subtle); }
</style>
