<script lang="ts">
  import Icon from "./Icon.svelte";
  import { toasts } from "./toast.svelte";

  const toast = $derived(toasts.current);
</script>

<div class="host" aria-live="polite">
  {#if toast}
    {#key toast.id}
    <div
      class="toast"
      role="status"
      onmouseenter={() => toasts.pause()}
      onmouseleave={(event) => {
        const node = event.currentTarget;
        if (node instanceof HTMLElement && node.contains(document.activeElement)) return;
        toasts.resume();
      }}
      onfocusin={() => toasts.pause()}
      onfocusout={(event) => {
        const node = event.currentTarget;
        if (node instanceof HTMLElement && node.matches(":hover")) return;
        toasts.resume();
      }}
    >
      {#if toast.kind === "success"}<Icon name="circle-check" size="sm" />{/if}
      {#if toast.kind === "error"}<Icon name="circle-alert" size="sm" />{/if}
      <p class="msg text-body-m">{toast.message}</p>
      {#if toast.kind !== "error" && toast.actionLabel}
        <button type="button" class="act text-label-m" onclick={() => toasts.action()}>{toast.actionLabel}</button>
      {/if}
      {#if toast.kind === "error"}
        {#if toast.actionLabel}
          <button type="button" class="act text-label-m" onclick={() => toasts.action()}>{toast.actionLabel}</button>
        {/if}
        <button type="button" class="icon-btn" aria-label="Dismiss" onclick={() => toasts.dismiss()}>
          <Icon name="x" size="sm" />
        </button>
      {/if}
      {#if toast.kind !== "error"}<span class="count" aria-hidden="true"></span>{/if}
    </div>
    {/key}
  {/if}
</div>

<style>
  .host { pointer-events: none; }
  .toast {
    pointer-events: auto;
    position: relative;
    display: flex;
    align-items: center;
    gap: var(--space-12);
    min-height: var(--size-touch-min);
    padding: var(--space-12) var(--space-16);
    border-radius: var(--comp-radius-control-l);
    background: var(--c-surface-inverse);
    color: var(--c-text-inverse);
    box-shadow: var(--elevation-3);
    overflow: hidden;
  }
  .msg { margin: 0; flex: 1; }
  .act, .icon-btn {
    min-height: var(--size-touch-min);
    min-width: var(--size-touch-min);
    border: 0;
    background: transparent;
    color: inherit;
    cursor: pointer;
    font: inherit;
  }
  .act:focus-visible, .icon-btn:focus-visible {
    outline: var(--comp-stroke-focus) solid var(--c-focus-ring);
    outline-offset: var(--space-2);
  }
  .count {
    position: absolute;
    left: 0;
    right: 0;
    bottom: 0;
    height: var(--comp-countdown-height);
    background: var(--c-accent-default);
    transform-origin: left center;
    animation: shrink var(--motion-duration-toast-hold) var(--motion-ease-linear) forwards;
  }
  .toast:hover .count, .toast:focus-within .count { animation-play-state: paused; }
  @keyframes shrink { to { transform: scaleX(0); } }
  @media (prefers-reduced-motion: reduce) {
    .count { animation: none; }
  }
</style>
