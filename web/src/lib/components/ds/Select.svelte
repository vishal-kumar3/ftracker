<script lang="ts">
  import Icon from "./Icon.svelte";

  type Option = { value: string; label: string };

  type Props = {
    id: string;
    label: string;
    value: string;
    options: readonly Option[];
    helper?: string;
    disabled?: boolean;
    onchange?: (value: string) => void;
  };

  let { id, label, value = $bindable(), options, helper, disabled = false, onchange }: Props = $props();
</script>

<div class="select-field">
  <label for={id}>{label}</label>
  <div class="control" class:disabled>
    <select {id} {disabled} bind:value onchange={() => onchange?.(value)}>
      {#each options as option (option.value)}
        <option value={option.value}>{option.label}</option>
      {/each}
    </select>
    <Icon name="chevron-down" size="xs" />
  </div>
  {#if helper}<p class="helper">{helper}</p>{/if}
</div>

<style>
  .select-field {
    display: grid;
    gap: var(--space-4);
  }

  label {
    color: var(--v3-text-2);
    font: var(--v3-type-label-s);
  }

  .control {
    position: relative;
    display: flex;
    align-items: center;
    min-height: var(--space-48);
    border: 1px solid var(--v3-line-control);
    border-radius: var(--radius-md);
    background: var(--v3-surface-1);
    color: var(--v3-text-1);
  }

  .control:focus-within {
    outline: 2px solid var(--c-focus-ring);
    outline-offset: 2px;
  }

  .control.disabled {
    opacity: 0.5;
  }

  select {
    flex: 1;
    min-width: 0;
    height: 100%;
    padding: 0 var(--space-40) 0 var(--space-16);
    border: 0;
    background: transparent;
    color: inherit;
    font: var(--v3-type-body-m);
    appearance: none;
    cursor: pointer;
  }

  select:focus {
    outline: none;
  }

  .control :global(svg) {
    position: absolute;
    right: var(--space-16);
    pointer-events: none;
    color: var(--v3-text-2);
  }

  .helper {
    margin: 0;
    color: var(--v3-text-3);
    font: var(--v3-type-body-s);
  }
</style>
