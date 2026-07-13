<script lang="ts">
  type Props = {
    title: string;
    body: string;
    actionLabel?: string;
    onAction?: () => void;
  };

  let { title, body, actionLabel, onAction }: Props = $props();
</script>

<section class="empty" role="status">
  <h2>{title}</h2>
  <p>{body}</p>
  {#if actionLabel && onAction}
    <button type="button" onclick={onAction}>{actionLabel}</button>
  {/if}
</section>

<style>
  .empty {
    padding: calc(var(--space) * 4) 0;
  }

  h2 {
    margin: 0 0 var(--space);
    font-size: 1.1rem;
    font-weight: 600;
  }

  p {
    margin: 0 0 calc(var(--space) * 2);
    color: var(--brand-on-surface-variant);
    max-width: 36rem;
  }

  button {
    padding: calc(var(--space) * 1.25) calc(var(--space) * 2);
    border: none;
    border-radius: 4px;
    background: var(--brand-primary);
    color: var(--brand-on-primary);
  }
</style>
