<script lang="ts">
  import type { Snippet } from "svelte";

  type Props = {
    title: string;
    sub?: string;
    actions?: Snippet;
  };

  let { title, sub, actions }: Props = $props();
</script>

<header class="page-header">
  <div class="text">
    <h1>{title}</h1>
    {#if sub}<p class="sub">{sub}</p>{/if}
  </div>
  {#if actions}<div class="actions">{@render actions()}</div>{/if}
</header>

<style>
  .page-header {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: var(--space-16);
    min-height: var(--space-48);
  }

  h1 {
    margin: 0;
    color: var(--v3-text-1);
    font: var(--v3-type-title-l);
    letter-spacing: var(--v3-track-title-l);
  }

  .sub {
    margin: var(--space-4) 0 0;
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }

  .actions {
    display: flex;
    align-items: center;
    gap: var(--space-8);
    flex: none;
  }
</style>
