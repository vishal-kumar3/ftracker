<script lang="ts">
  import Icon from "./Icon.svelte";

  type Props = {
    label: string;
    selected?: boolean;
    dropdown?: boolean;
    expanded?: boolean;
    onclick: (event: MouseEvent) => void;
  };

  let { label, selected = false, dropdown = false, expanded = false, onclick }: Props = $props();
</script>

<button
  type="button"
  class="chip text-label-m"
  class:selected
  aria-pressed={dropdown ? undefined : selected}
  aria-haspopup={dropdown ? "listbox" : undefined}
  aria-expanded={dropdown ? expanded : undefined}
  {onclick}
>
  {label}
  {#if dropdown}<Icon name="chevron-down" size="sm" />{/if}
</button>

<style>
  .chip {
    position: relative;
    display: inline-flex;
    align-items: center;
    gap: var(--space-4);
    min-height: var(--comp-pill-height);
    padding-inline: var(--space-12);
    border: 1px solid var(--c-border-strong);
    border-radius: var(--radius-full);
    background: var(--c-surface-raised);
    color: var(--c-text-primary);
    cursor: pointer;
    font: inherit;
  }
  .chip:focus-visible {
    outline: var(--comp-stroke-focus) solid var(--c-focus-ring);
    outline-offset: var(--space-2);
  }
  .chip::after {
    content: "";
    position: absolute;
    left: 0;
    right: 0;
    top: 50%;
    height: var(--size-touch-min);
    transform: translateY(-50%);
  }
  .selected {
    background: var(--c-surface-inverse);
    color: var(--c-text-inverse);
    border-color: transparent;
  }
</style>
