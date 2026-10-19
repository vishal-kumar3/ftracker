<script lang="ts">
  import Icon from "./Icon.svelte";

  type Props = { title: string; titleId: string; onclose: (event: MouseEvent) => void; handle?: boolean };

  let { title, titleId, onclose, handle = false }: Props = $props();
</script>

<header class="sheet">
  {#if handle}<span class="handle" aria-hidden="true"></span>{/if}
  <h2 id={titleId} class="text-title-m">{title}</h2>
  <button type="button" class="close" aria-label="Close" onclick={onclose}>
    <Icon name="x" size="sm" />
  </button>
</header>

<style>
  .sheet {
    display: grid;
    grid-template-columns: 1fr auto;
    align-items: center;
    gap: var(--space-8);
    color: var(--c-text-primary);
  }
  .handle {
    grid-column: 1 / -1;
    justify-self: center;
    width: var(--comp-handle-width);
    height: var(--comp-handle-height);
    border-radius: var(--radius-full);
    background: var(--c-border-strong);
  }
  h2 { margin: 0; }
  .close {
    display: grid;
    place-items: center;
    width: var(--size-touch-min);
    height: var(--size-touch-min);
    border: 0;
    border-radius: var(--radius-full);
    background: transparent;
    color: var(--c-text-primary);
    cursor: pointer;
  }
  .close:focus-visible {
    outline: var(--comp-stroke-focus) solid var(--c-focus-ring);
    outline-offset: var(--space-2);
  }
</style>
