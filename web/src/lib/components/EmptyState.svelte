<script lang="ts">
  type Props = {
    title: string;
    body: string;
    actionLabel?: string;
    onAction?: () => void;
  };

  let { title, body, actionLabel, onAction }: Props = $props();
</script>

<section class="empty panel" role="status">
  <h2 class="section-title">{title}</h2>
  <p class="section-hint">{body}</p>
  {#if actionLabel && onAction}
    <button type="button" class="btn btn-primary" onclick={onAction}>{actionLabel}</button>
  {/if}
</section>

<style>
  .empty {
    padding: calc(var(--space) * 2.5);
  }

  .section-title {
    margin-bottom: calc(var(--space) * 0.75);
  }

  .section-hint {
    margin: 0 0 calc(var(--space) * 1.75);
    max-width: 36rem;
  }

  .empty:not(:has(.btn)) .section-hint {
    margin-bottom: 0;
  }
</style>
