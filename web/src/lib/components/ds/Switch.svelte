<script lang="ts">
  import type { HTMLButtonAttributes } from "svelte/elements";

  type Props = {
    checked?: boolean;
    label: string;
    labelVisible?: boolean;
    disabled?: boolean;
    labelledBy?: string;
    onchange?: (checked: boolean) => void;
  } & Omit<HTMLButtonAttributes, "type" | "disabled" | "role" | "onclick" | "onchange">;

  let {
    checked = $bindable(false),
    label,
    labelVisible = false,
    disabled = false,
    labelledBy,
    onchange,
    ...rest
  }: Props = $props();

  function toggle(): void {
    if (disabled) return;
    checked = !checked;
    onchange?.(checked);
  }
</script>

<button
  type="button"
  class="switch"
  role="switch"
  aria-checked={checked}
  aria-labelledby={labelledBy}
  aria-label={labelledBy ? undefined : label}
  {disabled}
  onclick={toggle}
  {...rest}
>
  <span class="track" aria-hidden="true"><span class="thumb"></span></span>
  {#if labelVisible && !labelledBy}<span class="text-label-m">{label}</span>{/if}
</button>

<style>
  .switch {
    position: relative;
    display: inline-flex;
    align-items: center;
    gap: var(--space-12);
    min-width: var(--size-touch-min);
    min-height: var(--size-touch-min);
    padding: 0;
    border: 0;
    background: transparent;
    color: var(--c-text-primary);
    cursor: pointer;
    font: inherit;
  }
  .switch:focus-visible {
    outline: var(--comp-stroke-focus) solid var(--c-focus-ring);
    outline-offset: var(--space-2);
  }
  .switch:disabled { cursor: not-allowed; color: var(--c-text-tertiary); }
  .track {
    display: flex;
    align-items: center;
    width: var(--comp-switch-width);
    height: var(--comp-switch-height);
    padding: var(--space-2);
    border-radius: var(--radius-full);
    background: var(--c-border-strong);
  }
  .switch[aria-checked="true"] .track { background: var(--c-accent-default); }
  .switch:disabled .track { background: var(--c-surface-sunken); }
  .thumb {
    width: calc(var(--comp-switch-height) - var(--space-4));
    height: calc(var(--comp-switch-height) - var(--space-4));
    border-radius: var(--radius-full);
    background: var(--c-surface-raised);
    transition: transform var(--motion-duration-quick) var(--motion-ease-standard);
  }
  .switch[aria-checked="true"] .thumb { transform: translateX(calc(var(--comp-switch-width) - var(--comp-switch-height))); }
  @media (prefers-reduced-motion: reduce) {
    .thumb { transition: none; }
  }
</style>
