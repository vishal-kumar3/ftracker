<script lang="ts">
  import { categoryVisual } from "./logic";
  import Icon from "./Icon.svelte";

  type Props = {
    categoryId: string | null;
    label: string;
    shortcut?: number;
    state: "default" | "suggested" | "selected";
    /** Custom category emoji (Figma Glyph=Emoji); replaces the icon on the other-bg tile. */
    emoji?: string | null;
    onselect: (event: MouseEvent) => void;
  };

  let { categoryId, label, shortcut, state, emoji = null, onselect }: Props = $props();

  const visual = $derived(categoryVisual(categoryId));
</script>

<button
  type="button"
  class="key {state}"
  aria-pressed={state === "selected"}
  aria-keyshortcuts={shortcut === undefined ? undefined : String(shortcut)}
  onclick={onselect}
>
  {#if shortcut !== undefined}<span class="num text-label-s">{shortcut}</span>{/if}
  <span class="tile" style:color={visual.fg} style:background={visual.bg}>
    {#if emoji}<span class="text-title-m" aria-hidden="true">{emoji}</span>{:else}<Icon name={visual.icon} size="md" />{/if}
  </span>
  <span class="name text-label-s">{label}</span>
  {#if state === "suggested"}<span class="likely text-eyebrow">Likely</span>{/if}
</button>

<style>
  .key {
    position: relative;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: var(--space-4);
    width: var(--comp-category-key-width);
    min-height: var(--size-touch-min);
    padding: var(--space-8);
    border: 1px solid var(--c-border-subtle);
    border-radius: var(--comp-radius-control-m);
    background: var(--c-surface-raised);
    color: var(--c-text-primary);
    cursor: pointer;
    font: inherit;
  }
  .key:focus-visible {
    outline: var(--comp-stroke-focus) solid var(--c-focus-ring);
    outline-offset: var(--space-2);
  }
  .suggested { border: var(--space-2) solid var(--c-accent-default); }
  .selected { background: var(--c-accent-default); color: var(--c-text-on-accent); border-color: transparent; }
  .tile {
    display: grid;
    place-items: center;
    width: var(--comp-tile-lg);
    height: var(--comp-tile-lg);
    border-radius: var(--radius-sm);
  }
  .num { color: var(--c-text-tertiary); }
  .selected .num, .selected .likely { color: var(--c-text-on-accent); }
  .likely { color: var(--c-accent-on-subtle); }
</style>
