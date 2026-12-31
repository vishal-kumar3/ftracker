<script lang="ts">
  import type { Snippet } from "svelte";
  import { focusTrap } from "./focusTrap";

  type Props = {
    open: boolean;
    title: string;
    onclose: () => void;
    actions?: Snippet;
    children: Snippet;
  };

  let { open, title, onclose, actions, children }: Props = $props();

  let seq: number = 0;
  const titleId: string = `ds-dialog-title-${++seq}`;
</script>

{#if open}
  <div class="scrim" aria-hidden="true" onclick={onclose}></div>
  <div
    class="dialog"
    role="dialog"
    aria-modal="true"
    aria-labelledby={titleId}
    use:focusTrap={{ onEscape: onclose, trap: true }}
  >
    <h2 id={titleId}>{title}</h2>
    <div class="body">{@render children()}</div>
    {#if actions}<div class="actions">{@render actions()}</div>{/if}
  </div>
{/if}

<style>
  .scrim {
    position: fixed;
    inset: 0;
    z-index: 70;
    background: var(--v3-fx-scrim);
  }

  .dialog {
    position: fixed;
    top: 50%;
    left: 50%;
    z-index: 71;
    display: grid;
    gap: var(--space-16);
    width: min(480px, calc(100vw - var(--space-32)));
    max-height: calc(100vh - var(--space-48));
    overflow-y: auto;
    padding: var(--space-24);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-lg);
    background: var(--v3-surface-1);
    color: var(--v3-text-1);
    box-shadow: 0 24px 48px var(--v3-fx-shadow);
    transform: translate(-50%, -50%);
  }

  h2 {
    margin: 0;
    font: var(--v3-type-title-m);
    letter-spacing: var(--v3-track-title-m);
  }

  .body {
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }

  .actions {
    display: flex;
    flex-wrap: wrap;
    justify-content: flex-end;
    gap: var(--space-8);
  }
</style>
