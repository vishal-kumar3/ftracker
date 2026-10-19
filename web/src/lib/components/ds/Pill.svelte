<script lang="ts">
  import Icon from "./Icon.svelte";
  import { STATUS_TONES, type StatusTone } from "./logic";
  import type { IconName } from "./icons";

  type Props = { tone: StatusTone; label: string; icon?: IconName };

  let { tone, label, icon }: Props = $props();

  const visual = $derived(STATUS_TONES[tone]);
  const glyph = $derived(icon ?? visual.icon);
</script>

<span class="pill text-label-s" style:color={visual.fg} style:background={visual.bg}>
  <Icon name={glyph} size="xs" />
  {label}
</span>

<style>
  .pill {
    display: inline-flex;
    align-items: center;
    gap: var(--space-4);
    min-height: var(--comp-pill-height);
    padding-inline: var(--space-8);
    border-radius: var(--radius-full);
  }
</style>
