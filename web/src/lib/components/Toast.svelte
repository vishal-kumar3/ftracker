<script lang="ts">
  import type { ToastState } from "../store/ledger.svelte";

  type Props = {
    toast: ToastState;
    onDismiss: () => void;
  };

  let { toast, onDismiss }: Props = $props();
</script>

{#if toast}
  <div class="toast" role="status">
    <span>{toast.message}</span>
    <div class="actions">
      {#if toast.actionLabel && toast.onAction}
        <button
          type="button"
          onclick={() => {
            toast?.onAction?.();
            onDismiss();
          }}
        >
          {toast.actionLabel}
        </button>
      {/if}
      <button type="button" class="dismiss" onclick={onDismiss} aria-label="Dismiss">×</button>
    </div>
  </div>
{/if}

<style>
  .toast {
    position: fixed;
    right: calc(var(--space) * 3);
    bottom: calc(var(--space) * 3);
    display: flex;
    gap: calc(var(--space) * 2);
    align-items: center;
    max-width: min(24rem, calc(100vw - 3rem));
    padding: calc(var(--space) * 1.5) calc(var(--space) * 2);
    border: 1px solid var(--border);
    border-radius: 4px;
    background: var(--brand-surface);
    box-shadow: 0 8px 24px color-mix(in srgb, var(--brand-on-surface) 12%, transparent);
    z-index: 20;
  }

  .actions {
    display: flex;
    gap: var(--space);
    align-items: center;
  }

  button {
    border: none;
    background: transparent;
    color: var(--brand-primary);
    font-weight: 500;
  }

  .dismiss {
    color: var(--brand-on-surface-variant);
    font-size: 1.2rem;
    line-height: 1;
  }
</style>
