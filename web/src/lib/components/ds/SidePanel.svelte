<script lang="ts">
  import type { Snippet } from "svelte";
  import Icon from "./Icon.svelte";
  import { focusTrap } from "./focusTrap";

  type Props = {
    open: boolean;
    title: string;
    onclose: () => void;
    /** Docked panels sit in the page grid (no scrim, no focus trap), so the list stays usable beside them. */
    docked?: boolean;
    footer?: Snippet;
    children: Snippet;
  };

  let { open, title, onclose, docked = false, footer, children }: Props = $props();

  let seq: number = 0;
  const titleId: string = `ds-panel-title-${++seq}`;
</script>

{#if open}
  {#if !docked}
    <div class="scrim" aria-hidden="true" onclick={onclose}></div>
  {/if}
  <div
    class="panel"
    class:docked
    role="dialog"
    aria-modal={docked ? undefined : "true"}
    aria-labelledby={titleId}
    use:focusTrap={{ onEscape: onclose, trap: !docked }}
  >
    <header>
      <h2 id={titleId}>{title}</h2>
      <button type="button" class="close" aria-label="Close" onclick={onclose}>
        <Icon name="x" size="sm" />
      </button>
    </header>
    <div class="body">{@render children()}</div>
    {#if footer}<footer>{@render footer()}</footer>{/if}
  </div>
{/if}

<style>
  .scrim {
    position: fixed;
    inset: 0;
    z-index: 60;
    background: var(--v3-fx-scrim);
  }

  .panel {
    position: fixed;
    top: 0;
    right: 0;
    bottom: 0;
    z-index: 61;
    display: grid;
    grid-template-rows: auto minmax(0, 1fr) auto;
    width: min(440px, 100vw);
    border-left: 1px solid var(--v3-line-soft);
    background: var(--v3-surface-1);
    color: var(--v3-text-1);
    box-shadow: 0 24px 48px var(--v3-fx-shadow);
  }

  .panel.docked {
    position: sticky;
    top: 0;
    z-index: auto;
    height: 100vh;
    box-shadow: none;
  }

  header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-12);
    padding: var(--space-24) var(--space-24) var(--space-16);
  }

  h2 {
    margin: 0;
    font: var(--v3-type-title-m);
    letter-spacing: var(--v3-track-title-m);
  }

  .close {
    display: grid;
    place-items: center;
    width: var(--space-48);
    height: var(--space-48);
    margin-right: calc(var(--space-8) * -1);
    border: 0;
    border-radius: var(--radius-full);
    background: transparent;
    color: var(--v3-text-2);
    cursor: pointer;
  }

  .close:hover {
    background: var(--v3-surface-2);
  }

  .body {
    min-height: 0;
    overflow-y: auto;
    padding: 0 var(--space-24);
  }

  footer {
    display: flex;
    align-items: center;
    justify-content: flex-end;
    gap: var(--space-8);
    padding: var(--space-16) var(--space-24) var(--space-24);
    border-top: 1px solid var(--v3-line-soft);
  }

  @media (prefers-reduced-motion: no-preference) {
    .panel:not(.docked) {
      animation: panel-in var(--motion-duration-standard) var(--motion-ease-decelerate);
    }
  }

  @keyframes panel-in {
    from {
      transform: translateX(12px);
      opacity: 0;
    }
  }
</style>
