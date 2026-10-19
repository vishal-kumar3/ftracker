<script lang="ts">
  import { formatInrMajor } from "../../format/money";
  import Icon from "./Icon.svelte";
  import { budgetProgress, categoryVisual } from "./logic";

  type Props = {
    categoryId: string | null;
    label: string;
    spentMinor: number;
    capMinor: number;
    pacePercent?: number | null;
    caption?: string;
  };

  let { categoryId, label, spentMinor, capMinor, pacePercent = null, caption }: Props = $props();

  const visual = $derived(categoryVisual(categoryId));
  const progress = $derived(budgetProgress(spentMinor, capMinor));
  const shownPercent: number = $derived(Math.min(100, progress.percent));
  const footer: string = $derived.by(() => {
    if (progress.state === "over") return `${formatInrMajor(progress.overMinor)} over budget`;
    const left: string = `${formatInrMajor(progress.remainingMinor)} left`;
    return caption ? `${left} · ${caption}` : left;
  });
</script>

<section class="bar" aria-label="{label}, {progress.percent}%">
  <header class="head">
    <span class="tile" style:color={visual.fg} style:background={visual.bg} aria-hidden="true">
      <Icon name={visual.icon} size="sm" />
    </span>
    <span class="name text-title-s">{label}</span>
    <span class="nums text-label-m">
      {formatInrMajor(spentMinor)}
      <span class="cap">/ {formatInrMajor(capMinor)}</span>
    </span>
  </header>
  <div class="track">
    <span class="fill fill-{progress.state}" style:width="{shownPercent}%"></span>
    {#if pacePercent !== null}
      <span class="pace" style:left="{Math.min(100, Math.max(0, pacePercent))}%" aria-hidden="true"></span>
    {/if}
  </div>
  <p class="foot text-body-s" class:over={progress.state === "over"}>
    {#if progress.state === "over"}<Icon name="triangle-alert" size="xs" />{/if}
    {footer}
    <span class="pct">{progress.percent}%</span>
  </p>
</section>

<style>
  .bar {
    display: flex;
    flex-direction: column;
    gap: var(--space-8);
    padding: var(--space-16);
    border-radius: var(--comp-radius-control-l);
    background: var(--c-surface-raised);
    color: var(--c-text-primary);
  }
  .head { display: flex; align-items: center; gap: var(--space-8); }
  .tile {
    display: grid;
    place-items: center;
    width: var(--comp-tile-sm);
    height: var(--comp-tile-sm);
    border-radius: var(--radius-sm);
  }
  .name { flex: 1; }
  .cap { color: var(--c-text-tertiary); }
  .track {
    position: relative;
    height: var(--comp-bar);
    border-radius: var(--radius-full);
    background: var(--c-surface-sunken);
    overflow: hidden;
  }
  .fill {
    display: block;
    height: 100%;
    max-width: 100%;
    transform-origin: left center;
    animation: grow var(--motion-duration-slow) var(--motion-ease-emphasized);
  }
  .fill-under { background: var(--c-accent-default); }
  .fill-near { background: var(--c-status-warning); }
  .fill-over { background: var(--c-status-overdue); }
  .pace {
    position: absolute;
    top: 50%;
    width: var(--comp-pace-marker-width);
    height: var(--comp-pace-marker-height);
    background: var(--c-text-primary);
    transform: translate(-50%, -50%);
  }
  .foot {
    display: flex;
    align-items: center;
    gap: var(--space-4);
    margin: 0;
    color: var(--c-text-secondary);
  }
  .foot.over { color: var(--c-status-overdue); }
  .pct { margin-left: auto; color: var(--c-text-tertiary); }
  @keyframes grow {
    from { transform: scaleX(0); }
    to { transform: scaleX(1); }
  }
  @media (prefers-reduced-motion: reduce) {
    .fill { animation: none; }
  }
</style>
