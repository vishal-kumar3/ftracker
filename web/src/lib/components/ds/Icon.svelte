<script lang="ts">
  import "./components.css";
  import { ICONS, type IconName } from "./icons";

  type Props = { name: IconName; size?: "badge" | "xs" | "sm" | "md" | "lg"; label?: string };

  let { name, size = "lg", label }: Props = $props();
</script>

<svg
  class="icon {size}"
  viewBox="0 0 24 24"
  fill="none"
  stroke="currentColor"
  stroke-width="1.75"
  stroke-linecap="round"
  stroke-linejoin="round"
  focusable="false"
  role={label ? "img" : undefined}
  aria-label={label}
  aria-hidden={label ? undefined : "true"}
>
  {#each ICONS[name] as d}<path {d} />{/each}
</svg>

<style>
  .icon { flex: none; width: var(--icon-size); height: var(--icon-size); }
  .badge { --icon-size: var(--comp-icon-badge); }
  .xs { --icon-size: var(--comp-icon-xs); }
  .sm { --icon-size: var(--comp-icon-sm); }
  .md { --icon-size: var(--comp-icon-md); }
  .lg { --icon-size: var(--comp-icon-lg); }
</style>
