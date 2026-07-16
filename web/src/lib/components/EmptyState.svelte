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
  <h2>{title}</h2>
  <p>{body}</p>
  {#if actionLabel && onAction}
    <button type="button" class="btn btn-primary" onclick={onAction}>{actionLabel}</button>
  {/if}
</section>

<style>
  .empty {
    padding: calc(var(--space) * 3);
  }

  h2 {
    margin: 0 0 var(--space);
    font-size: 1.05rem;
    font-weight: 600;
  }

  p {
    margin: 0 0 calc(var(--space) * 2);
    color: var(--brand-on-surface-variant);
    max-width: 36rem;
  }
</style>
