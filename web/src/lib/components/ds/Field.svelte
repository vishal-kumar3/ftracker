<script lang="ts">
  import Icon from "./Icon.svelte";

  type Props = {
    label: string;
    value?: string;
    id?: string;
    prefix?: string;
    helper?: string;
    error?: string;
    placeholder?: string;
    inputmode?: "text" | "decimal" | "numeric" | "tel" | "email" | "search" | "url" | "none";
    type?: string;
    disabled?: boolean;
  };

  let {
    label,
    value = $bindable(""),
    id,
    prefix,
    helper,
    error,
    placeholder,
    inputmode,
    type = "text",
    disabled = false,
  }: Props = $props();

  const uid: string = $props.id();
  const fieldId: string = $derived(id ?? uid);
  const describedBy: string | undefined = $derived(error ? `${fieldId}-error` : helper ? `${fieldId}-help` : undefined);
</script>

<div class="field">
  <label class="text-label-m" for={fieldId}>{label}</label>
  <div class="box" class:invalid={Boolean(error)}>
    {#if prefix}<span class="prefix text-body-l" aria-hidden="true">{prefix}</span>{/if}
    <input
      id={fieldId}
      class="text-body-l"
      {type}
      {placeholder}
      {inputmode}
      {disabled}
      bind:value
      aria-invalid={error ? "true" : undefined}
      aria-describedby={describedBy}
    />
  </div>
  {#if error}
    <p class="msg text-body-s" id="{fieldId}-error">
      <Icon name="circle-alert" size="xs" />
      {error}
    </p>
  {:else if helper}
    <p class="help text-body-s" id="{fieldId}-help">{helper}</p>
  {/if}
</div>

<style>
  .field { display: flex; flex-direction: column; gap: var(--space-8); color: var(--c-text-primary); }
  .box {
    display: flex;
    align-items: center;
    gap: var(--space-8);
    min-height: var(--size-touch-min);
    padding-inline: var(--space-12);
    border: 1px solid var(--c-border-strong);
    border-radius: var(--comp-radius-control-m);
    background: var(--c-surface-raised);
  }
  .box:focus-within {
    outline: var(--comp-stroke-focus) solid var(--c-focus-ring);
    outline-offset: var(--space-2);
  }
  .invalid { border-color: var(--c-status-overdue); }
  .prefix { color: var(--c-text-tertiary); }
  input {
    flex: 1;
    min-width: 0;
    border: 0;
    background: transparent;
    color: var(--c-text-primary);
    font: inherit;
  }
  input:focus { outline: none; }
  .msg, .help { display: flex; align-items: center; gap: var(--space-4); margin: 0; }
  .msg { color: var(--c-status-overdue); }
  .help { color: var(--c-text-tertiary); }
</style>
