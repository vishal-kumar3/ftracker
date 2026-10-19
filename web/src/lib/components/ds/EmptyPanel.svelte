<script lang="ts">
  import type { IconName } from "./icons";
  import Button from "./Button.svelte";
  import Icon from "./Icon.svelte";

  type Kind = "inboxZero" | "noResults" | "captureOff";

  type Props = {
    kind: Kind;
    title: string;
    body: string;
    actionLabel?: string;
    onaction?: (event: MouseEvent) => void;
  };

  let { kind, title, body, actionLabel, onaction }: Props = $props();

  const icon: IconName = $derived(
    kind === "inboxZero" ? "party-popper" : kind === "noResults" ? "search" : "bell",
  );
</script>

<section class="empty">
  <div class="rings {kind}" aria-hidden="true">
    <div class="inner"><Icon name={icon} /></div>
  </div>
  <h2 class="text-title-m">{title}</h2>
  <p class="text-body-m">{body}</p>
  {#if actionLabel}
    <Button onclick={onaction}>{actionLabel}</Button>
  {/if}
</section>

<style>
  .empty {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: var(--space-12);
    text-align: center;
    color: var(--c-text-primary);
  }
  .rings {
    display: grid;
    place-items: center;
    width: var(--comp-ring-outer);
    height: var(--comp-ring-outer);
    border-radius: var(--radius-full);
  }
  .inboxZero { background: var(--c-status-warning-subtle); color: var(--c-status-warning); }
  .noResults { background: var(--c-surface-sunken); color: var(--c-text-secondary); }
  .captureOff { background: var(--c-accent-subtle); color: var(--c-accent-on-subtle); }
  .inner {
    display: grid;
    place-items: center;
    width: var(--comp-ring-inner);
    height: var(--comp-ring-inner);
    border-radius: var(--radius-full);
    background: var(--c-surface-raised);
  }
  h2, p { margin: 0; }
  p { max-width: var(--comp-empty-body-max); color: var(--c-text-secondary); }
</style>
