<script lang="ts">
  import { CATEGORIES, labelCategory } from "../categories";

  type Props = {
    value: string | null;
    disabled?: boolean;
    onChange: (categoryId: string | null) => void;
  };

  let { value, disabled = false, onChange }: Props = $props();
</script>

<select
  class="control picker"
  {disabled}
  value={value ?? ""}
  aria-label="Category"
  onchange={(event) => {
    const next = (event.currentTarget as HTMLSelectElement).value;
    onChange(next === "" ? null : next);
  }}
>
  <option value="">Uncategorized</option>
  {#each CATEGORIES as category}
    <option value={category}>{labelCategory(category)}</option>
  {/each}
</select>

<style>
  .picker {
    min-width: 10rem;
    min-height: 36px;
    padding: calc(var(--space) * 0.5) calc(var(--space) * 1);
    font-size: 0.9rem;
  }

  .picker:disabled {
    opacity: 0.6;
  }
</style>
