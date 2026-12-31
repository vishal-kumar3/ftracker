<script lang="ts">
  import type { Snippet } from "svelte";

  type Props = {
    title: string;
    body?: string;
    actions?: Snippet;
  };

  let { title, body, actions }: Props = $props();
</script>

<section class="empty">
  <h2>{title}</h2>
  {#if body}<p>{body}</p>{/if}
  {#if actions}<div class="actions">{@render actions()}</div>{/if}
</section>

<style>
  .empty {
    display: grid;
    justify-items: center;
    gap: var(--space-12);
    padding: var(--space-48) var(--space-24);
    text-align: center;
  }

  h2 {
    margin: 0;
    color: var(--v3-text-1);
    font: var(--v3-type-title-m);
    letter-spacing: var(--v3-track-title-m);
  }

  p {
    max-width: 52ch;
    margin: 0;
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }

  .actions {
    display: flex;
    flex-wrap: wrap;
    justify-content: center;
    gap: var(--space-8);
    margin-top: var(--space-8);
  }
</style>
