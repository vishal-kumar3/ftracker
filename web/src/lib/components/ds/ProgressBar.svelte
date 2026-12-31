<script lang="ts" module>
  export type ProgressTone = "neutral" | "attention" | "over";
</script>

<script lang="ts">
  type Props = {
    /** Visible fill, 0–100 (clamped). The words beside the bar carry the state; colour is extra. */
    percent: number;
    label: string;
    tone?: ProgressTone;
    /** Optional pace or day marker, 0–100. */
    marker?: number | null;
  };

  let { percent, label, tone = "neutral", marker = null }: Props = $props();

  const fill: number = $derived(Math.max(0, Math.min(100, percent)));
  const mark: number | null = $derived(marker === null ? null : Math.max(0, Math.min(100, marker)));
</script>

<div class="track" role="progressbar" aria-label={label} aria-valuemin="0" aria-valuemax="100" aria-valuenow={Math.round(fill)}>
  <span class="fill {tone}" style:width="{fill}%"></span>
  {#if mark !== null}<span class="marker" style:left="{mark}%"></span>{/if}
</div>

<style>
  .track {
    position: relative;
    height: var(--space-8);
    overflow: hidden;
    border-radius: var(--radius-full);
    background: var(--v3-surface-3);
  }

  .fill {
    display: block;
    height: 100%;
    border-radius: inherit;
    background: var(--v3-text-1);
  }

  .fill.attention {
    background: var(--v3-state-attention);
  }

  .fill.over {
    background: var(--v3-state-over);
  }

  .marker {
    position: absolute;
    top: calc(var(--space-4) * -1 + 2px);
    bottom: calc(var(--space-4) * -1 + 2px);
    width: var(--space-2);
    background: var(--v3-text-2);
  }
</style>
