<script lang="ts">
  import type { Snippet } from "svelte";
  import type { HTMLButtonAttributes } from "svelte/elements";
  import Icon from "./Icon.svelte";
  import type { IconName } from "./icons";

  type Props = {
    variant?: "primary" | "secondary" | "tonal" | "ghost" | "danger";
    size?: "l" | "m";
    icon?: IconName;
    loading?: boolean;
    disabled?: boolean;
    type?: "button" | "submit" | "reset";
    onclick?: (event: MouseEvent) => void;
    children: Snippet;
  } & Omit<HTMLButtonAttributes, "type" | "disabled" | "children" | "onclick">;

  let {
    variant = "primary",
    size = "l",
    icon,
    loading = false,
    disabled = false,
    type = "button",
    onclick,
    children,
    ...rest
  }: Props = $props();

  function onClick(event: MouseEvent): void {
    if (!loading) {
      onclick?.(event);
      return;
    }
    event.preventDefault();
  }
</script>

<button
  class="btn {variant} {size}"
  {...rest}
  {type}
  disabled={!loading && disabled}
  aria-disabled={loading ? "true" : undefined}
  aria-busy={loading ? "true" : undefined}
  onclick={onClick}
>
  {#if loading}
    <Icon name="loader-circle" size="sm" />
  {:else if icon}
    <Icon name={icon} size="sm" />
  {/if}
  <span class="label">{@render children()}</span>
</button>

<style>
  .btn {
    position: relative;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    gap: var(--space-8);
    padding-inline: var(--space-16);
    border: 1px solid transparent;
    background: transparent;
    color: var(--c-text-primary);
    cursor: pointer;
    font: inherit;
  }
  .btn:focus-visible {
    outline: var(--comp-stroke-focus) solid var(--c-focus-ring);
    outline-offset: var(--space-2);
  }
  .l {
    min-height: var(--comp-button-height-l);
    border-radius: var(--comp-radius-control-l);
  }
  .m {
    min-height: var(--comp-button-height-m);
    border-radius: var(--comp-radius-control-m);
  }
  .m::after {
    content: "";
    position: absolute;
    left: 0;
    right: 0;
    top: 50%;
    height: var(--size-touch-min);
    transform: translateY(-50%);
  }
  .primary { background: var(--c-accent-default); color: var(--c-text-on-accent); }
  .primary:hover:not(:disabled):not([aria-busy="true"]) { background: var(--c-accent-pressed); }
  .secondary { background: var(--c-surface-raised); border-color: var(--c-border-strong); }
  .tonal { background: var(--c-accent-subtle); color: var(--c-accent-on-subtle); }
  .ghost { color: var(--c-accent-default); }
  .danger { background: var(--c-status-overdue); color: var(--c-text-on-accent); }
  .btn:disabled { background: var(--c-surface-sunken); color: var(--c-text-tertiary); border-color: transparent; cursor: not-allowed; }
  .ghost:disabled, .tonal:disabled { background: transparent; }
  .label { display: inline-flex; }
  .btn :global(.icon) { animation: none; }
  .btn[aria-busy="true"] { cursor: progress; }
  .btn[aria-busy="true"] :global(.icon) {
    animation: spin var(--motion-duration-slow) var(--motion-ease-linear) infinite;
  }
  @media (prefers-reduced-motion: reduce) {
    .btn[aria-busy="true"] :global(.icon) { animation: none; }
  }
  @keyframes spin { to { transform: rotate(360deg); } }
</style>
