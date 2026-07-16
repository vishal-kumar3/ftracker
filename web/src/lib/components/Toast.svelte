<script lang="ts">
  import type { ToastState } from "../store/ledger.svelte";

  type Props = {
    toast: ToastState;
    onDismiss: () => void;
  };

  let { toast, onDismiss }: Props = $props();
</script>

{#if toast}
  <div class="toast panel" role="status">
    <span>{toast.message}</span>
    <div class="actions">
      {#if toast.actionLabel && toast.onAction}
        <button
          type="button"
          class="btn btn-ghost action"
          onclick={() => {
            toast?.onAction?.();
            onDismiss();
          }}
        >
          {toast.actionLabel}
        </button>
      {/if}
      <button type="button" class="btn btn-ghost dismiss" onclick={onDismiss} aria-label="Dismiss"
        >×</button
      >
    </div>
  </div>
{/if}

<style>
  .toast {
    position: fixed;
    right: max(var(--page-pad-x), calc(var(--space) * 2));
    bottom: max(var(--page-pad-y), calc(var(--space) * 2));
    z-index: 60;
    display: flex;
    gap: calc(var(--space) * 1.5);
    align-items: center;
    max-width: min(24rem, calc(100vw - 2rem));
    padding: calc(var(--space) * 1.5) calc(var(--space) * 1.75);
  }

  .actions {
    display: flex;
    gap: calc(var(--space) * 0.25);
    align-items: center;
    margin-left: auto;
  }

  .action,
  .dismiss {
    min-height: 36px;
    padding: calc(var(--space) * 0.5) calc(var(--space) * 0.75);
  }

  .action {
    color: var(--brand-primary);
    font-weight: 500;
  }

  .dismiss {
    color: var(--brand-on-surface-variant);
    font-size: 1.2rem;
    line-height: 1;
  }
</style>
