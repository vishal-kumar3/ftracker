<script lang="ts">
  import type { IconName } from "./icons";
  import Icon from "./Icon.svelte";
  import Switch from "./Switch.svelte";

  type Props = {
    icon: IconName;
    title: string;
    subtitle?: string;
    trailing: "chevron" | "switch" | "value";
    value?: string;
    checked?: boolean;
    onclick?: (event: MouseEvent) => void;
  };

  let {
    icon,
    title,
    subtitle,
    trailing,
    value,
    checked = $bindable(false),
    onclick,
  }: Props = $props();

  const titleId: string = $props.id();
</script>

{#if trailing === "chevron"}
  <button type="button" class="row" {onclick}>
    <Icon name={icon} />
    <span class="copy">
      <span class="text-title-s">{title}</span>
      {#if subtitle}<span class="sub text-body-s">{subtitle}</span>{/if}
    </span>
    <Icon name="chevron-right" size="sm" />
  </button>
{:else}
  <div class="row static">
    <Icon name={icon} />
    <span class="copy">
      <span id={titleId} class="text-title-s">{title}</span>
      {#if subtitle}<span class="sub text-body-s">{subtitle}</span>{/if}
    </span>
    {#if trailing === "switch"}
      <Switch bind:checked label={title} labelledBy={titleId} />
    {:else}
      <span class="text-label-m">{value}</span>
    {/if}
  </div>
{/if}

<style>
  .row {
    display: flex;
    align-items: center;
    gap: var(--space-12);
    width: 100%;
    min-height: var(--size-touch-min);
    padding: var(--space-8) var(--space-16);
    border: 0;
    background: transparent;
    color: var(--c-text-primary);
    text-align: left;
    font: inherit;
  }
  button.row { cursor: pointer; }
  button.row:focus-visible {
    outline: var(--comp-stroke-focus) solid var(--c-focus-ring);
    outline-offset: var(--space-2);
  }
  .copy { display: flex; flex-direction: column; flex: 1; min-width: 0; }
  .sub { color: var(--c-text-tertiary); }
  .static :global(.switch) { margin-left: auto; }
</style>
