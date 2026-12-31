<script lang="ts" generics="T extends string">
  type Option = { value: T; label: string; count?: number };

  type Props = {
    label: string;
    options: readonly Option[];
    value: T;
    onchange: (value: T) => void;
  };

  let { label, options, value, onchange }: Props = $props();

  const idBase: string = $derived(label.toLowerCase().replace(/[^a-z0-9]+/g, "-"));

  function move(event: KeyboardEvent, from: number): void {
    const step: number = event.key === "ArrowRight" ? 1 : event.key === "ArrowLeft" ? -1 : 0;
    if (step === 0) return;
    event.preventDefault();
    const next: Option = options[(from + step + options.length) % options.length];
    onchange(next.value);
    document.getElementById(`${idBase}-${next.value}`)?.focus();
  }
</script>

<div class="segmented" role="tablist" aria-label={label}>
  {#each options as option, index (option.value)}
    {@const on: boolean = option.value === value}
    <button
      id={`${idBase}-${option.value}`}
      type="button"
      role="tab"
      class="segment"
      class:on
      aria-selected={on}
      tabindex={on ? 0 : -1}
      onclick={() => onchange(option.value)}
      onkeydown={(event) => move(event, index)}
    >
      {option.label}{#if option.count !== undefined}<span class="count">{option.count}</span>{/if}
    </button>
  {/each}
</div>

<style>
  .segmented {
    display: inline-flex;
    gap: var(--space-4);
    padding: var(--space-4);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-full);
    background: var(--v3-surface-2);
  }

  .segment {
    display: inline-flex;
    align-items: center;
    gap: var(--space-8);
    min-height: var(--space-40);
    padding: 0 var(--space-16);
    border: 0;
    border-radius: var(--radius-full);
    background: transparent;
    color: var(--v3-text-2);
    font: var(--v3-type-label-m);
    cursor: pointer;
  }

  .segment.on {
    background: var(--v3-action-fill);
    color: var(--v3-action-on);
  }

  .segment:focus-visible {
    outline: 2px solid var(--c-focus-ring);
    outline-offset: 2px;
  }

  .count {
    font-variant-numeric: tabular-nums;
    opacity: 0.8;
  }
</style>
