<script lang="ts">
  import { bankMark } from "./logic";

  type Props = { bankCode: string | null; size: "sm" | "md" | "lg" };

  let { bankCode, size }: Props = $props();

  const visual = $derived(bankMark(bankCode));
</script>

<span class="mark {size} text-label-s" style:color={visual.fg} style:background={visual.bg} aria-hidden="true">
  {visual.monogram}
</span>

<style>
  .mark {
    display: inline-grid;
    place-items: center;
    flex: none;
    border-radius: var(--radius-full);
    font-weight: 600;
  }
  .sm { width: var(--comp-tile-xs); height: var(--comp-tile-xs); }
  .md { width: var(--comp-tile-md); height: var(--comp-tile-md); }
  .lg { width: var(--comp-tile-xl); height: var(--comp-tile-xl); }
</style>
