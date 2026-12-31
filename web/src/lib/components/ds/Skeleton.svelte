<script lang="ts">
  type Props = {
    width?: string;
    height?: string;
    radius?: string;
  };

  let { width = "100%", height = "var(--space-16)", radius = "var(--radius-xs)" }: Props = $props();
</script>

<span class="skeleton" style:width style:height style:border-radius={radius} aria-hidden="true"></span>

<style>
  /* Static on purpose: a loading block that holds its layout, with no looping motion. */
  .skeleton {
    display: block;
    background: var(--v3-surface-2);
  }
</style>
