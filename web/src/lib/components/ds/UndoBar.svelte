<script lang="ts">
  import { untrack } from "svelte";
  import Icon from "./Icon.svelte";

  type Props = {
    message: string;
    actionLabel?: string;
    onAction?: () => void;
    onDismiss: () => void;
    /** "error" stays until dismissed or retried; "undo" holds for `holdMs` then calls onDismiss. */
    tone?: "undo" | "error";
    holdMs?: number;
  };

  let { message, actionLabel, onAction, onDismiss, tone = "undo", holdMs = 5000 }: Props = $props();

  $effect(() => {
    if (tone === "error") return;
    const timer: ReturnType<typeof setTimeout> = setTimeout(() => untrack(() => onDismiss()), holdMs);
    return () => clearTimeout(timer);
  });
</script>

<div class="undo-bar" class:error={tone === "error"} role="status" aria-live="polite">
  {#if tone === "error"}<Icon name="triangle-alert" size="sm" />{/if}
  <p class="message">{message}</p>
  {#if actionLabel && onAction}
    <button type="button" class="action" onclick={() => onAction?.()}>{actionLabel}</button>
  {/if}
  <button type="button" class="dismiss" aria-label="Dismiss" onclick={() => onDismiss()}>
    <Icon name="x" size="sm" />
  </button>
</div>

<style>
  .undo-bar {
    position: fixed;
    bottom: var(--space-24);
    left: 50%;
    z-index: 80;
    display: flex;
    align-items: center;
    gap: var(--space-12);
    max-width: min(560px, calc(100vw - var(--space-32)));
    padding: var(--space-8) var(--space-8) var(--space-8) var(--space-16);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-full);
    background: var(--v3-surface-3);
    color: var(--v3-text-1);
    box-shadow: 0 12px 28px var(--v3-fx-shadow);
    transform: translateX(-50%);
  }

  .undo-bar.error {
    background: var(--v3-state-over-bg);
    color: var(--v3-state-over);
  }

  .message {
    margin: 0;
    font: var(--v3-type-body-m);
  }

  .action {
    min-height: var(--space-40);
    padding: 0 var(--space-12);
    border: 0;
    border-radius: var(--radius-full);
    background: transparent;
    color: inherit;
    font: var(--v3-type-label-m);
    text-decoration: underline;
    cursor: pointer;
  }

  .dismiss {
    display: grid;
    place-items: center;
    width: var(--space-40);
    height: var(--space-40);
    border: 0;
    border-radius: var(--radius-full);
    background: transparent;
    color: inherit;
    cursor: pointer;
  }

  .action:focus-visible,
  .dismiss:focus-visible {
    outline: 2px solid currentColor;
    outline-offset: 2px;
  }
</style>
