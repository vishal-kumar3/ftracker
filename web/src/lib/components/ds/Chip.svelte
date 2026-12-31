<script lang="ts">
  import type { Snippet } from "svelte";
  import Icon from "./Icon.svelte";
  import type { IconName } from "./icons";

  type Props = {
    selected: boolean;
    count?: number;
    icon?: IconName;
    onclick?: () => void;
    children: Snippet;
  };

  let { selected, count, icon, onclick, children }: Props = $props();
</script>

<button type="button" class="chip" class:selected aria-pressed={selected} onclick={() => onclick?.()}>
  {#if icon}<Icon name={icon} size="xs" />{/if}
  <span class="label">{@render children()}</span>
  {#if count !== undefined}<span class="count">{count}</span>{/if}
</button>

<style>
  .chip {
    display: inline-flex;
    align-items: center;
    gap: var(--space-8);
    min-height: var(--space-40);
    padding: 0 var(--space-16);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-full);
    background: var(--v3-surface-2);
    color: var(--v3-text-1);
    font: var(--v3-type-label-m);
    cursor: pointer;
  }

  .chip:hover {
    background: var(--v3-surface-3);
  }

  .chip.selected {
    border-color: var(--v3-action-fill);
    background: var(--v3-action-fill);
    color: var(--v3-action-on);
  }

  .chip:focus-visible {
    outline: 2px solid var(--c-focus-ring);
    outline-offset: 2px;
  }

  .count {
    font-variant-numeric: tabular-nums;
    opacity: 0.8;
  }
</style>
